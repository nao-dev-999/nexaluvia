output "aws_cloudwatch_event_rule_job_watch" {
  value = [for v in aws_cloudwatch_event_rule.job_watch : { arn = v.arn }]
}

output "aws_cloudwatch_event_rule_security_event" {
  value = { for k, v in aws_cloudwatch_event_rule.security_event : k => { arn = v.arn, name = v.name } }
}
