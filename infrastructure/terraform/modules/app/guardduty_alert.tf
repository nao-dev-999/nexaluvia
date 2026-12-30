variable "enable_guardduty_alerts" {
  type    = bool
  default = false
}
locals {
  guardduty_alert_enabled = var.enable_guardduty_alerts && contains(["dev", "prod"], var.environment)
}
resource "aws_cloudwatch_event_rule" "guardduty" {
  count = local.guardduty_alert_enabled ? 1 : 0
  name  = "${local.name}-guardduty-high"
  event_pattern = jsonencode({
    source        = ["aws.guardduty"]
    "detail-type" = ["GuardDuty Finding"]
    detail        = { severity = [{ numeric = [">=", 7] }] }
  })
}
resource "aws_cloudwatch_log_group" "guardduty" {
  count             = local.guardduty_alert_enabled ? 1 : 0
  name              = "/aws/events/${local.name}-guardduty-high"
  retention_in_days = 90
}
resource "aws_cloudwatch_log_resource_policy" "guardduty" {
  count       = local.guardduty_alert_enabled ? 1 : 0
  policy_name = "${local.name}-guardduty-events"
  policy_document = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = ["events.amazonaws.com", "delivery.logs.amazonaws.com"] }
      Action    = ["logs:CreateLogStream", "logs:PutLogEvents"]
      Resource  = "${aws_cloudwatch_log_group.guardduty[0].arn}:*"
    }]
  })
}
resource "aws_cloudwatch_event_target" "guardduty" {
  count      = local.guardduty_alert_enabled ? 1 : 0
  rule       = aws_cloudwatch_event_rule.guardduty[0].name
  arn        = aws_cloudwatch_log_group.guardduty[0].arn
  depends_on = [aws_cloudwatch_log_resource_policy.guardduty]
}
resource "aws_cloudwatch_log_metric_filter" "guardduty" {
  count          = local.guardduty_alert_enabled ? 1 : 0
  name           = "${local.name}-guardduty-high"
  log_group_name = aws_cloudwatch_log_group.guardduty[0].name
  pattern        = ""
  metric_transformation {
    name      = "HighSeverityFinding"
    namespace = "Nexaluvia/${var.environment}/Security"
    value     = "1"
  }
}
resource "aws_cloudwatch_metric_alarm" "guardduty" {
  count               = local.guardduty_alert_enabled ? 1 : 0
  alarm_name          = "${local.name}-guardduty-high"
  namespace           = "Nexaluvia/${var.environment}/Security"
  metric_name         = "HighSeverityFinding"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alert.arn]
}
