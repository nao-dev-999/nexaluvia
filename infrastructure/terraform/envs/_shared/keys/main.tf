module "kms" {
  source      = "../../../modules/kms"
  account_id  = var.account_id
  environment = var.environment
  providers   = { aws = aws, aws.osaka = aws.osaka }
}
