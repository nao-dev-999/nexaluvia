variable "enable_security_events" {
  type    = bool
  default = false
}
locals {
  security_enabled = var.enable_security_events && var.environment != "dev"
  security_patterns = { for k, pattern in {
    malware = jsonencode({
      source        = ["aws.guardduty"]
      "detail-type" = ["GuardDuty Malware Protection Object Scan Result"]
      detail = {
        s3ObjectDetails   = { bucketName = [var.bucket_names["images"], var.bucket_names["files"]] }
        scanResultDetails = { scanResultStatus = [{ "anything-but" = "NO_THREATS_FOUND" }] }
      }
    })
    config = jsonencode({
      source        = ["aws.config"]
      "detail-type" = ["Config Rules Compliance Change"]
      detail        = { newEvaluationResult = { complianceType = ["NON_COMPLIANT"] } }
    })
    rotation = jsonencode({
      source        = ["aws.secretsmanager"]
      "detail-type" = ["AWS Service Event via CloudTrail"]
      detail        = { eventSource = ["secretsmanager.amazonaws.com"], eventName = ["RotationFailed"] }
    })
    emergency = jsonencode({
      source        = [{ prefix = "aws." }]
      "detail-type" = ["AWS API Call via CloudTrail", "AWS Console Sign In via CloudTrail"]
      detail        = { userIdentity = { userName = ["ec-emergency"] } }
    })
  } : k => pattern if local.security_enabled && (k == "malware" || var.environment == "prod") }
}
data "archive_file" "security_event" {
  count       = local.security_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/security_event.py"
  output_path = "${path.root}/.terraform/security_event.zip"
}
resource "aws_cloudwatch_log_group" "security_event" {
  count             = local.security_enabled ? 1 : 0
  name              = "/aws/lambda/${local.name}-security-events"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_iam_role" "security_event" {
  count = local.security_enabled ? 1 : 0
  name  = "${local.name}-security-events"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "security_event" {
  count = local.security_enabled ? 1 : 0
  role  = aws_iam_role.security_event[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "cloudfront:CreateInvalidation", Resource = aws_cloudfront_distribution.main.arn },
      { Effect = "Allow", Action = "sns:Publish", Resource = aws_sns_topic.alert.arn },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = aws_kms_key.alert.arn },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.security_event[0].arn}:*" }
    ]
  })
}
resource "aws_lambda_function" "security_event" {
  count            = local.security_enabled ? 1 : 0
  function_name    = "${local.name}-security-events"
  role             = aws_iam_role.security_event[0].arn
  runtime          = "python3.13"
  architectures    = ["arm64"]
  handler          = "security_event.handler"
  filename         = data.archive_file.security_event[0].output_path
  source_code_hash = data.archive_file.security_event[0].output_base64sha256
  timeout          = 30
  environment {
    variables = {
      BUCKETS = jsonencode([var.bucket_names["images"], var.bucket_names["files"]])
      IMAGES  = var.bucket_names["images"]
      DIST    = aws_cloudfront_distribution.main.id
      TOPIC   = aws_sns_topic.alert.arn
    }
  }
  depends_on = [aws_iam_role_policy.security_event]
}
resource "aws_cloudwatch_event_rule" "security_event" {
  for_each      = local.security_patterns
  name          = "${local.name}-security-${each.key}"
  event_pattern = each.value
}
resource "aws_lambda_permission" "security_event" {
  for_each      = aws_cloudwatch_event_rule.security_event
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.security_event[0].function_name
  principal     = "events.amazonaws.com"
  source_arn    = each.value.arn
}
resource "aws_cloudwatch_event_target" "security_event" {
  for_each   = aws_cloudwatch_event_rule.security_event
  rule       = each.value.name
  arn        = aws_lambda_function.security_event[0].arn
  depends_on = [aws_lambda_permission.security_event]
}
