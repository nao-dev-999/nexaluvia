resource "aws_sns_topic" "edge_alert" {
  provider          = aws.global
  count             = var.environment == "dev" ? 0 : 1
  name              = "${var.local_name}-edge-alert"
  kms_master_key_id = var.aws_kms_key_edge_alert[0].arn
}

resource "aws_sns_topic_subscription" "edge_alert" {
  provider  = aws.global
  for_each  = var.environment == "dev" ? toset([]) : var.alert_emails
  topic_arn = aws_sns_topic.edge_alert[0].arn
  protocol  = "email"
  endpoint  = each.value
}

resource "aws_sns_topic_policy" "edge_alert" {
  provider = aws.global
  count    = var.environment == "dev" ? 0 : 1
  arn      = aws_sns_topic.edge_alert[0].arn
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "sns:*", Resource = aws_sns_topic.edge_alert[0].arn },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = "sns:Publish", Resource = aws_sns_topic.edge_alert[0].arn, Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } } }
    ]
  })
}

resource "aws_sns_topic" "alert" {
  name              = var.environment == "prod" ? "prod-alert-mid" : "${var.local_name}-alerts"
  kms_master_key_id = var.aws_kms_key_alert.arn
}

resource "aws_sns_topic_subscription" "email" {
  for_each  = var.alert_emails
  topic_arn = aws_sns_topic.alert.arn
  protocol  = "email"
  endpoint  = each.value
}

resource "aws_sns_topic_policy" "alert" {
  arn    = aws_sns_topic.alert.arn
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "sns:*", Resource = aws_sns_topic.alert.arn },
      {
        Effect    = "Allow"
        Principal = { Service = "cloudwatch.amazonaws.com" }
        Action    = "sns:Publish"
        Resource  = aws_sns_topic.alert.arn
        Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
      }
    ]
  })
}

resource "aws_sns_topic" "high" {
  count             = var.environment == "prod" ? 1 : 0
  name              = "prod-alert-high"
  kms_master_key_id = var.aws_kms_key_alert.arn
}

resource "aws_sns_topic_policy" "high" {
  count  = var.environment == "prod" ? 1 : 0
  arn    = aws_sns_topic.high[0].arn
  policy = jsonencode({ Version = "2012-10-17", Statement = [
    { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "sns:*", Resource = aws_sns_topic.high[0].arn },
    { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = "sns:Publish", Resource = aws_sns_topic.high[0].arn, Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } } }
  ] })
}

resource "aws_sns_topic_subscription" "high" {
  for_each  = var.environment == "prod" ? var.alert_emails : toset([])
  topic_arn = aws_sns_topic.high[0].arn
  protocol  = "email"
  endpoint  = each.value
}

resource "aws_sns_topic" "singapore_canary" {
  provider          = aws.singapore
  count             = var.local_singapore_enabled ? 1 : 0
  name              = "${var.local_name}-canary-high"
  kms_master_key_id = var.aws_kms_key_singapore_canary[0].arn
}

resource "aws_sns_topic_policy" "singapore_canary" {
  provider = aws.singapore
  count    = var.local_singapore_enabled ? 1 : 0
  arn      = aws_sns_topic.singapore_canary[0].arn
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "sns:*", Resource = var.local_singapore_topic },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = "sns:Publish", Resource = var.local_singapore_topic, Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = "arn:aws:cloudwatch:ap-southeast-1:${var.account_id}:alarm:${var.local_name}-canary-*" } } }
    ]
  })
}

resource "aws_sns_topic_subscription" "singapore_canary" {
  provider  = aws.singapore
  for_each  = var.local_singapore_enabled ? var.alert_emails : toset([])
  topic_arn = aws_sns_topic.singapore_canary[0].arn
  protocol  = "email"
  endpoint  = each.value
}
