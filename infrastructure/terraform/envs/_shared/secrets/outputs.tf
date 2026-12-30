output "arns" { value = { for k, v in module.secretsmanager.aws_secretsmanager_secret_main : k => v.arn } }
