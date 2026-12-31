output "aws_cloudwatch_log_group_approval" {
  value = [for v in aws_cloudwatch_log_group.approval : { arn = v.arn }]
}

output "aws_cloudwatch_log_group_classified" {
  value = { for k, v in aws_cloudwatch_log_group.classified : k => { name = v.name } }
}

output "aws_cloudwatch_log_group_guardduty" {
  value = [for v in aws_cloudwatch_log_group.guardduty : { arn = v.arn }]
}

output "aws_cloudwatch_log_group_job" {
  value = { for k, v in aws_cloudwatch_log_group.job : k => { name = v.name } }
}

output "aws_cloudwatch_log_group_job_watch" {
  value = [for v in aws_cloudwatch_log_group.job_watch : { arn = v.arn }]
}

output "aws_cloudwatch_log_group_main" {
  value = { for k, v in aws_cloudwatch_log_group.main : k => { name = v.name } }
}

output "aws_cloudwatch_log_group_operator_control" {
  value = [for v in aws_cloudwatch_log_group.operator_control : { arn = v.arn }]
}

output "aws_cloudwatch_log_group_screen_maintenance" {
  value = [for v in aws_cloudwatch_log_group.screen_maintenance : { arn = v.arn }]
}

output "aws_cloudwatch_log_group_security_event" {
  value = [for v in aws_cloudwatch_log_group.security_event : { arn = v.arn }]
}

output "aws_cloudwatch_log_group_waf" {
  value = { arn = aws_cloudwatch_log_group.waf.arn }
}

output "aws_cloudwatch_log_group_workflow" {
  value = { for k, v in aws_cloudwatch_log_group.workflow : k => { arn = v.arn } }
}

output "aws_cloudwatch_metric_alarm_deploy_5xx" {
  value = { for k, v in aws_cloudwatch_metric_alarm.deploy_5xx : k => { alarm_name = v.alarm_name } }
}

output "aws_cloudwatch_metric_alarm_deploy_slow" {
  value = { for k, v in aws_cloudwatch_metric_alarm.deploy_slow : k => { alarm_name = v.alarm_name } }
}

output "ready_aws_cloudwatch_log_group_classified" {
  value      = [for v in aws_cloudwatch_log_group.classified : v.id]
  depends_on = [aws_cloudwatch_log_group.classified]
}

output "ready_aws_cloudwatch_log_resource_policy_guardduty" {
  value      = [for v in aws_cloudwatch_log_resource_policy.guardduty : v.id]
  depends_on = [aws_cloudwatch_log_resource_policy.guardduty]
}

output "approval_access_log_arn" {
  value = try(aws_cloudwatch_log_group.approval_access[0].arn, null)
}
