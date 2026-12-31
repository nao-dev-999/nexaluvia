output "aws_lambda_function_approval" {
  value = [for v in aws_lambda_function.approval : { arn = v.arn, invoke_arn = v.invoke_arn }]
}

output "aws_lambda_function_job_watch" {
  value = [for v in aws_lambda_function.job_watch : { arn = v.arn }]
}

output "aws_lambda_function_operator_control" {
  value = [for v in aws_lambda_function.operator_control : { arn = v.arn }]
}

output "aws_lambda_function_screen_maintenance" {
  value = [for v in aws_lambda_function.screen_maintenance : { arn = v.arn }]
}

output "aws_lambda_function_security_event" {
  value = [for v in aws_lambda_function.security_event : { arn = v.arn }]
}

output "ready_aws_lambda_permission_job_watch" {
  value      = [for v in aws_lambda_permission.job_watch : v.id]
  depends_on = [aws_lambda_permission.job_watch]
}

output "ready_aws_lambda_permission_security_event" {
  value      = [for v in aws_lambda_permission.security_event : v.id]
  depends_on = [aws_lambda_permission.security_event]
}
