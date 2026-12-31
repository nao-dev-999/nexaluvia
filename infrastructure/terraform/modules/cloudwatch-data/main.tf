resource "aws_cloudwatch_log_group" "postgresql" {
  name              = "/aws/rds/cluster/${var.local_name}/postgresql"
  retention_in_days = 14
  kms_key_id        = var.key_arn
}

resource "aws_cloudwatch_metric_alarm" "data" {
  for_each            = var.environment == "dev" ? {} : var.local_data_alarm_specs
  alarm_name          = "${var.local_name}-${each.key}"
  namespace           = each.value.namespace
  metric_name         = each.value.metric
  statistic           = each.value.statistic
  period              = 60
  evaluation_periods  = each.value.periods
  datapoints_to_alarm = each.value.periods == 5 ? 3 : each.value.periods
  threshold           = each.value.threshold
  comparison_operator = each.value.comparison
  dimensions          = each.value.dimensions
  treat_missing_data  = "notBreaching"
  alarm_actions       = var.alert_topic_arn == null ? [] : [var.alert_topic_arn]
  ok_actions          = var.alert_topic_arn == null ? [] : [var.alert_topic_arn]
}

resource "aws_cloudwatch_log_group" "rotation" {
  for_each          = var.db_rotation.targets
  name              = "/aws/lambda/${var.local_name}-db-rotation-${each.key}"
  retention_in_days = 14
  kms_key_id        = var.key_arn
}

resource "aws_cloudwatch_log_group" "search_audit" {
  name              = "/ec/${var.environment}/opensearch/audit"
  retention_in_days = 365
  kms_key_id        = var.key_arn
}

resource "aws_cloudwatch_log_resource_policy" "search_audit" {
  policy_name = "${var.local_name}-search-audit"
  policy_document = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "es.amazonaws.com" }
      Action    = ["logs:CreateLogStream", "logs:PutLogEvents"]
      Resource  = "${aws_cloudwatch_log_group.search_audit.arn}:*"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnEquals = { "aws:SourceArn" = "arn:aws:es:ap-northeast-1:${var.account_id}:domain/${var.local_name}" } }
    }]
  })
}
