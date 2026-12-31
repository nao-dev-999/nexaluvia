output "aws_iam_role_config" {
  value = { arn = aws_iam_role.config.arn }
}

output "ready_aws_iam_role_policy_delivery" {
  value      = aws_iam_role_policy.delivery.id
  depends_on = [aws_iam_role_policy.delivery]
}

output "ready_aws_iam_role_policy_attachment_config" {
  value      = aws_iam_role_policy_attachment.config.id
  depends_on = [aws_iam_role_policy_attachment.config]
}
