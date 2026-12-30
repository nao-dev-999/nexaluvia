locals {
  high_topic_arn = var.environment == "prod" ? aws_sns_topic.high[0].arn : aws_sns_topic.alert.arn
}
resource "aws_sns_topic" "high" {
  count             = var.environment == "prod" ? 1 : 0
  name              = "prod-alert-high"
  kms_master_key_id = aws_kms_key.alert.arn
}
resource "aws_sns_topic_policy" "high" {
  count = var.environment == "prod" ? 1 : 0
  arn   = aws_sns_topic.high[0].arn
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
output "alert_high_topic_arn" { value = local.high_topic_arn }

locals {
  utilization_warnings = { for entry in flatten([for service in keys(local.active_services) : [for metric in ["CPU", "Memory"] : { service = service, metric = metric }]]) : "${entry.service}-${lower(entry.metric)}" => entry }
}
resource "aws_cloudwatch_metric_alarm" "utilization_warn" {
  for_each            = local.utilization_warnings
  alarm_name          = "${local.name}-${each.key}-warn"
  namespace           = "AWS/ECS"
  metric_name         = "${each.value.metric}Utilization"
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 70
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "missing"
  dimensions          = { ClusterName = local.name, ServiceName = each.value.service }
}
resource "aws_cloudwatch_composite_alarm" "utilization_warn" {
  for_each      = local.utilization_warnings
  alarm_name    = "${local.name}-${each.key}-warn-only"
  alarm_rule    = "ALARM(\"${aws_cloudwatch_metric_alarm.utilization_warn[each.key].alarm_name}\") AND OK(\"${each.value.metric == "CPU" ? aws_cloudwatch_metric_alarm.ecs_cpu[each.value.service].alarm_name : aws_cloudwatch_metric_alarm.ecs_memory[each.value.service].alarm_name}\")"
  alarm_actions = [aws_sns_topic.alert.arn]
  ok_actions    = [aws_sns_topic.alert.arn]
}
