moved {
  from = aws_secretsmanager_secret.main
  to   = module.secretsmanager.aws_secretsmanager_secret.main
}

moved {
  from = aws_secretsmanager_secret_rotation.main
  to   = module.secretsmanager.aws_secretsmanager_secret_rotation.main
}
