variable "screen_maintenance_secret_arn" {
  type    = string
  default = null
  validation {
    condition     = var.screen_maintenance_secret_arn == null ? true : can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", var.screen_maintenance_secret_arn))
    error_message = "Use a dedicated maintenance-operator secret ARN."
  }
}
locals {
  screen_maintenance_enabled = var.screen_maintenance_secret_arn != null
  screen_maintenance_name    = "${local.name}-screen-maintenance"
  maintenance_eni_actions    = ["ec2:CreateNetworkInterface", "ec2:DescribeNetworkInterfaces", "ec2:DeleteNetworkInterface", "ec2:AssignPrivateIpAddresses", "ec2:UnassignPrivateIpAddresses", "ec2:DescribeSubnets"]
}
data "archive_file" "screen_maintenance" {
  count       = local.screen_maintenance_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/screen_maintenance.py"
  output_path = "${path.root}/.terraform/screen_maintenance.zip"
}
resource "aws_security_group" "screen_maintenance" {
  count       = local.screen_maintenance_enabled ? 1 : 0
  name        = local.screen_maintenance_name
  description = "Screen maintenance Lambda only"
  vpc_id      = var.network.vpc_id
}
resource "aws_vpc_security_group_egress_rule" "maintenance_cache" {
  count                        = local.screen_maintenance_enabled ? 1 : 0
  security_group_id            = aws_security_group.screen_maintenance[0].id
  referenced_security_group_id = var.network.sg_ids.cache
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}
resource "aws_vpc_security_group_ingress_rule" "maintenance_cache" {
  count                        = local.screen_maintenance_enabled ? 1 : 0
  security_group_id            = var.network.sg_ids.cache
  referenced_security_group_id = aws_security_group.screen_maintenance[0].id
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}
resource "aws_vpc_security_group_egress_rule" "maintenance_https" {
  count             = local.screen_maintenance_enabled ? 1 : 0
  security_group_id = aws_security_group.screen_maintenance[0].id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}
resource "aws_cloudwatch_log_group" "screen_maintenance" {
  count             = local.screen_maintenance_enabled ? 1 : 0
  name              = "/aws/lambda/${local.screen_maintenance_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_iam_role" "screen_maintenance" {
  count = local.screen_maintenance_enabled ? 1 : 0
  name  = local.screen_maintenance_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "screen_maintenance" {
  count = local.screen_maintenance_enabled ? 1 : 0
  role  = aws_iam_role.screen_maintenance[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "secretsmanager:GetSecretValue", Resource = var.screen_maintenance_secret_arn },
      { Effect = "Allow", Action = "kms:Decrypt", Resource = var.data_key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com", "kms:EncryptionContext:SecretARN" = var.screen_maintenance_secret_arn } } },
      # AWS requires all-resource ENI permissions for Lambda VPC attachment.
      # Function code itself must never exercise these privileges.
      { Effect = "Allow", Action = local.maintenance_eni_actions, Resource = "*", Condition = { StringEquals = { "aws:RequestedRegion" = "ap-northeast-1" }, Null = { "lambda:SourceFunctionArn" = "true" } } },
      { Effect = "Deny", Action = concat(local.maintenance_eni_actions, ["ec2:DetachNetworkInterface"]), Resource = "*", Condition = { ArnEquals = { "lambda:SourceFunctionArn" = "arn:aws:lambda:ap-northeast-1:${var.account_id}:function:${local.screen_maintenance_name}" } } },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.screen_maintenance[0].arn}:*" }
    ]
  })
}
resource "aws_lambda_function" "screen_maintenance" {
  count                          = local.screen_maintenance_enabled ? 1 : 0
  function_name                  = local.screen_maintenance_name
  role                           = aws_iam_role.screen_maintenance[0].arn
  runtime                        = "python3.13"
  architectures                  = ["arm64"]
  handler                        = "screen_maintenance.handler"
  filename                       = data.archive_file.screen_maintenance[0].output_path
  source_code_hash               = data.archive_file.screen_maintenance[0].output_base64sha256
  timeout                        = 15
  reserved_concurrent_executions = 1
  vpc_config {
    subnet_ids         = var.network.subnets.app
    security_group_ids = [aws_security_group.screen_maintenance[0].id]
  }
  environment {
    variables = {
      REDIS_HOST = var.endpoints.cache
      SECRET_ARN = var.screen_maintenance_secret_arn
    }
  }
  lifecycle {
    precondition {
      condition     = startswith(var.screen_maintenance_secret_arn, "arn:aws:secretsmanager:ap-northeast-1:${var.account_id}:secret:")
      error_message = "Screen maintenance secret must belong to this environment account."
    }
  }
  depends_on = [aws_iam_role_policy.screen_maintenance]
}
output "screen_maintenance_arn" { value = try(aws_lambda_function.screen_maintenance[0].arn, null) }
