module "ecr" {
  source         = "../../../modules/ecr"
  local_services = local.services
  environment    = var.environment
}

module "iam" {
  source                 = "../../../modules/iam"
  local_services         = local.services
  local_name             = local.name
  local_trust            = local.trust
  local_repository_arns  = local.repository_arns
  account_id             = var.account_id
  environment            = var.environment
  key_arn                = var.key_arn
  secret_arns            = var.secret_arns
  local_buckets          = local.buckets
  mfa_key_arn            = var.mfa_key_arn
  runtime_db_secret_arns = var.runtime_db_secret_arns
}
