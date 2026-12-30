locals {
  singapore_canaries = var.environment == "prod" && var.synthetics.singapore_enabled ? { for k, v in local.canaries : k => v if !v.private } : {}
  singapore_enabled  = length(local.singapore_canaries) > 0
  singapore_topic    = "arn:aws:sns:ap-southeast-1:${var.account_id}:${local.name}-canary-high"
}
resource "aws_kms_key" "singapore_canary" {
  provider                = aws.singapore
  count                   = local.singapore_enabled ? 1 : 0
  description             = "${local.name} Singapore canary artifacts"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = ["kms:GenerateDataKey*", "kms:Decrypt"], Resource = "*", Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } } }
    ]
  })
}
resource "aws_s3_bucket" "singapore_canary" {
  provider = aws.singapore
  count    = local.singapore_enabled ? 1 : 0
  bucket   = "ec-${var.account_id}-prod-sg-canary"
}
resource "aws_s3_bucket_public_access_block" "singapore_canary" {
  provider                = aws.singapore
  count                   = local.singapore_enabled ? 1 : 0
  bucket                  = aws_s3_bucket.singapore_canary[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}
resource "aws_s3_bucket_server_side_encryption_configuration" "singapore_canary" {
  provider = aws.singapore
  count    = local.singapore_enabled ? 1 : 0
  bucket   = aws_s3_bucket.singapore_canary[0].id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = aws_kms_key.singapore_canary[0].arn
    }
  }
}
resource "aws_s3_bucket_policy" "singapore_canary" {
  provider = aws.singapore
  count    = local.singapore_enabled ? 1 : 0
  bucket   = aws_s3_bucket.singapore_canary[0].id
  policy = jsonencode({
    Version   = "2012-10-17",
    Statement = [{ Effect = "Deny", Principal = "*", Action = "s3:*", Resource = [aws_s3_bucket.singapore_canary[0].arn, "${aws_s3_bucket.singapore_canary[0].arn}/*"], Condition = { Bool = { "aws:SecureTransport" = "false" } } }]
  })
}
resource "aws_s3_bucket_lifecycle_configuration" "singapore_canary" {
  provider = aws.singapore
  count    = local.singapore_enabled ? 1 : 0
  bucket   = aws_s3_bucket.singapore_canary[0].id
  rule {
    id     = "expire"
    status = "Enabled"
    filter {}
    expiration { days = 31 }
    abort_incomplete_multipart_upload { days_after_initiation = 7 }
  }
}
resource "aws_iam_role" "singapore_canary" {
  for_each           = local.singapore_canaries
  name               = "${local.name}-sg-canary-${each.key}"
  assume_role_policy = jsonencode({ Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }] })
}
resource "aws_iam_role_policy" "singapore_canary" {
  for_each = local.singapore_canaries
  role     = aws_iam_role.singapore_canary[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["s3:PutObject", "s3:GetObject"], Resource = "${aws_s3_bucket.singapore_canary[0].arn}/${each.key}/*" },
      { Effect = "Allow", Action = "s3:GetBucketLocation", Resource = aws_s3_bucket.singapore_canary[0].arn },
      { Effect = "Allow", Action = "s3:ListAllMyBuckets", Resource = "*" },
      { Effect = "Allow", Action = ["kms:GenerateDataKey", "kms:Decrypt"], Resource = aws_kms_key.singapore_canary[0].arn, Condition = { StringEquals = { "kms:ViaService" = "s3.ap-southeast-1.amazonaws.com" } } },
      { Effect = "Allow", Action = ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents"], Resource = "arn:aws:logs:ap-southeast-1:${var.account_id}:log-group:/aws/lambda/cwsyn-${var.environment}-${each.key}-*" },
      { Effect = "Allow", Action = "cloudwatch:PutMetricData", Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = "CloudWatchSynthetics" } } }
    ]
  })
}
resource "aws_synthetics_canary" "singapore" {
  provider                 = aws.singapore
  for_each                 = local.singapore_canaries
  name                     = "${var.environment}-${each.key}"
  artifact_s3_location     = "s3://${aws_s3_bucket.singapore_canary[0].id}/${each.key}/"
  execution_role_arn       = aws_iam_role.singapore_canary[each.key].arn
  handler                  = "check.handler"
  runtime_version          = var.synthetics.runtime
  zip_file                 = data.archive_file.synthetics[each.key].output_path
  start_canary             = true
  success_retention_period = 31
  failure_retention_period = 31
  schedule { expression = "rate(1 minute)" }
  run_config {
    timeout_in_seconds = 30
    memory_in_mb       = 960
  }
  depends_on = [aws_iam_role_policy.singapore_canary, aws_s3_bucket_public_access_block.singapore_canary, aws_s3_bucket_server_side_encryption_configuration.singapore_canary, aws_s3_bucket_policy.singapore_canary]
}
resource "aws_sns_topic" "singapore_canary" {
  provider          = aws.singapore
  count             = local.singapore_enabled ? 1 : 0
  name              = "${local.name}-canary-high"
  kms_master_key_id = aws_kms_key.singapore_canary[0].arn
}
resource "aws_sns_topic_policy" "singapore_canary" {
  provider = aws.singapore
  count    = local.singapore_enabled ? 1 : 0
  arn      = aws_sns_topic.singapore_canary[0].arn
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "sns:*", Resource = local.singapore_topic },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = "sns:Publish", Resource = local.singapore_topic, Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = "arn:aws:cloudwatch:ap-southeast-1:${var.account_id}:alarm:${local.name}-canary-*" } } }
    ]
  })
}
resource "aws_sns_topic_subscription" "singapore_canary" {
  provider  = aws.singapore
  for_each  = local.singapore_enabled ? var.alert_emails : toset([])
  topic_arn = aws_sns_topic.singapore_canary[0].arn
  protocol  = "email"
  endpoint  = each.value
}
resource "aws_cloudwatch_metric_alarm" "singapore_canary" {
  provider            = aws.singapore
  for_each            = aws_synthetics_canary.singapore
  alarm_name          = "${local.name}-canary-${each.key}"
  namespace           = "CloudWatchSynthetics"
  metric_name         = "SuccessPercent"
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 3
  datapoints_to_alarm = 3
  threshold           = 100
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  dimensions          = { CanaryName = each.value.name }
  alarm_actions       = [aws_sns_topic.singapore_canary[0].arn]
}
