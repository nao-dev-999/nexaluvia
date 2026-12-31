module "secretsmanager" {
  source               = "../../../modules/secretsmanager"
  key_arn              = var.key_arn
  replica_key_arn      = var.replica_key_arn
  names                = var.names
  environment          = var.environment
  rotation_lambda_arns = var.rotation_lambda_arns
}
