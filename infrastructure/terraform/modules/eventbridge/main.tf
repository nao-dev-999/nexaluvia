resource "aws_cloudwatch_event_rule" "guardduty" {
  count         = var.local_guardduty_alert_enabled ? 1 : 0
  name          = "${var.local_name}-guardduty-high"
  event_pattern = jsonencode({
    source = ["aws.guardduty"]
    "detail-type" = ["GuardDuty Finding"]
    detail = { severity = [{ numeric = [">=", 7] }] }
  })
}

resource "terraform_data" "ready_aws_cloudwatch_event_target_guardduty" {
  input = [var.ready_aws_cloudwatch_log_resource_policy_guardduty]
}

resource "aws_cloudwatch_event_target" "guardduty" {
  count      = var.local_guardduty_alert_enabled ? 1 : 0
  rule       = aws_cloudwatch_event_rule.guardduty[0].name
  arn        = var.aws_cloudwatch_log_group_guardduty[0].arn
  depends_on = [terraform_data.ready_aws_cloudwatch_event_target_guardduty]
}

resource "aws_cloudwatch_event_rule" "job_watch" {
  count               = var.local_job_watch_enabled ? 1 : 0
  name                = var.local_job_watch_name
  schedule_expression = "rate(5 minutes)"
}

resource "terraform_data" "ready_aws_cloudwatch_event_target_job_watch" {
  input = [var.ready_aws_lambda_permission_job_watch]
}

resource "aws_cloudwatch_event_target" "job_watch" {
  count      = var.local_job_watch_enabled ? 1 : 0
  rule       = aws_cloudwatch_event_rule.job_watch[0].name
  arn        = var.aws_lambda_function_job_watch[0].arn
  depends_on = [terraform_data.ready_aws_cloudwatch_event_target_job_watch]
}

resource "aws_cloudwatch_event_rule" "security_event" {
  for_each      = var.local_security_patterns
  name          = "${var.local_name}-security-${each.key}"
  event_pattern = each.value
}

resource "terraform_data" "ready_aws_cloudwatch_event_target_security_event" {
  input = [var.ready_aws_lambda_permission_security_event]
}

resource "aws_cloudwatch_event_target" "security_event" {
  for_each   = aws_cloudwatch_event_rule.security_event
  rule       = each.value.name
  arn        = var.aws_lambda_function_security_event[0].arn
  depends_on = [terraform_data.ready_aws_cloudwatch_event_target_security_event]
}
