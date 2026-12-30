output "aws_secretsmanager_secret_main" {
  value = { for k, v in aws_secretsmanager_secret.main : k => { arn = v.arn } }
}
