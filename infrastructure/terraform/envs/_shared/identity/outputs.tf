output "execution_role_arns" {
  value = { for k, v in module.iam.aws_iam_role_execution : k => v.arn }
}

output "task_role_arns" {
  value = { for k, v in module.iam.aws_iam_role_task : k => v.arn }
}
