variable "enable_accounting_approval" {
  type    = bool
  default = false
}
locals {
  approval_enabled = var.enable_accounting_approval && contains(local.job_workflows, "90")
  approval_name    = "${local.name}-accounting-approval"
}
data "archive_file" "approval" {
  count       = local.approval_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/accounting_approval.py"
  output_path = "${path.root}/.terraform/accounting_approval.zip"
}
resource "aws_dynamodb_table" "approval" {
  count        = local.approval_enabled ? 1 : 0
  name         = local.approval_name
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "id"
  attribute {
    name = "id"
    type = "S"
  }
  ttl {
    attribute_name = "expires"
    enabled        = true
  }
  server_side_encryption { enabled = true }
}
resource "aws_cloudwatch_log_group" "approval" {
  count             = local.approval_enabled ? 1 : 0
  name              = "/aws/lambda/${local.approval_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_iam_role" "approval" {
  count = local.approval_enabled ? 1 : 0
  name  = local.approval_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "approval" {
  count = local.approval_enabled ? 1 : 0
  role  = aws_iam_role.approval[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["dynamodb:PutItem", "dynamodb:GetItem", "dynamodb:UpdateItem"], Resource = aws_dynamodb_table.approval[0].arn },
      { Effect = "Allow", Action = "states:SendTaskSuccess", Resource = "*" },
      { Effect = "Allow", Action = "sns:Publish", Resource = aws_sns_topic.alert.arn },
      { Effect = "Allow", Action = ["kms:GenerateDataKey", "kms:Decrypt"], Resource = aws_kms_key.alert.arn },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.approval[0].arn}:*" }
    ]
  })
}
resource "aws_lambda_function" "approval" {
  count            = local.approval_enabled ? 1 : 0
  function_name    = local.approval_name
  role             = aws_iam_role.approval[0].arn
  handler          = "accounting_approval.handler"
  runtime          = "python3.13"
  architectures    = ["arm64"]
  filename         = data.archive_file.approval[0].output_path
  source_code_hash = data.archive_file.approval[0].output_base64sha256
  timeout          = 30
  environment {
    variables = { TABLE = aws_dynamodb_table.approval[0].name, TOPIC = aws_sns_topic.alert.arn }
  }
  depends_on = [aws_iam_role_policy.approval]
}
resource "aws_apigatewayv2_api" "approval" {
  count         = local.approval_enabled ? 1 : 0
  name          = local.approval_name
  protocol_type = "HTTP"
}
resource "aws_apigatewayv2_integration" "approval" {
  count                  = local.approval_enabled ? 1 : 0
  api_id                 = aws_apigatewayv2_api.approval[0].id
  integration_type       = "AWS_PROXY"
  integration_uri        = aws_lambda_function.approval[0].invoke_arn
  payload_format_version = "2.0"
}
resource "aws_apigatewayv2_route" "approval" {
  for_each           = local.approval_enabled ? toset(["confirm", "approve"]) : toset([])
  api_id             = aws_apigatewayv2_api.approval[0].id
  route_key          = "POST /approvals/{id}/${each.key}"
  authorization_type = "AWS_IAM"
  target             = "integrations/${aws_apigatewayv2_integration.approval[0].id}"
}
resource "aws_apigatewayv2_stage" "approval" {
  count       = local.approval_enabled ? 1 : 0
  api_id      = aws_apigatewayv2_api.approval[0].id
  name        = "$default"
  auto_deploy = true
  default_route_settings {
    throttling_burst_limit = 5
    throttling_rate_limit  = 2
  }
}
resource "aws_lambda_permission" "approval_api" {
  for_each      = aws_apigatewayv2_route.approval
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.approval[0].function_name
  principal     = "apigateway.amazonaws.com"
  source_arn    = "${aws_apigatewayv2_api.approval[0].execution_arn}/$default/POST/approvals/*/${each.key}"
}
resource "aws_iam_role_policy" "workflow_approval" {
  count = local.approval_enabled ? 1 : 0
  role  = aws_iam_role.workflow[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = "lambda:InvokeFunction", Resource = aws_lambda_function.approval[0].arn }]
  })
}
output "accounting_approval" {
  value = local.approval_enabled ? {
    endpoint    = aws_apigatewayv2_api.approval[0].api_endpoint
    confirm_arn = "${aws_apigatewayv2_api.approval[0].execution_arn}/$default/POST/approvals/*/confirm"
    approve_arn = "${aws_apigatewayv2_api.approval[0].execution_arn}/$default/POST/approvals/*/approve"
  } : null
}
