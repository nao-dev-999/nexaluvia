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
