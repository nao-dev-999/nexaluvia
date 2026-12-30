output "aws_iam_role_execution" {
  value = { for k, v in aws_iam_role.execution : k => { arn = v.arn } }
}

output "aws_iam_role_task" {
  value = { for k, v in aws_iam_role.task : k => { arn = v.arn } }
}
