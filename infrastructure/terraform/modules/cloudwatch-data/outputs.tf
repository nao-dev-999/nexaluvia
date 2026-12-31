output "aws_cloudwatch_log_group_rotation" {
  value = { for k, v in aws_cloudwatch_log_group.rotation : k => { arn = v.arn } }
}

output "ready_aws_cloudwatch_log_group_postgresql" {
  value      = aws_cloudwatch_log_group.postgresql.id
  depends_on = [aws_cloudwatch_log_group.postgresql]
}

output "search_audit_log_arn" {
  value      = aws_cloudwatch_log_group.search_audit.arn
  depends_on = [aws_cloudwatch_log_resource_policy.search_audit]
}
