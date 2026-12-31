output "aws_lambda_function_rotation" {
  value = { for k, v in aws_lambda_function.rotation : k => { arn = v.arn } }
}

output "ready_aws_lambda_permission_rotation" {
  value      = [for v in aws_lambda_permission.rotation : v.id]
  depends_on = [aws_lambda_permission.rotation]
}
