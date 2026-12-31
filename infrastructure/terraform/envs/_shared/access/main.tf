module "iam" {
  source                          = "../../../modules/iam-access"
  local_name                      = local.name
  enable_release_roles            = var.enable_release_roles
  oidc_provider_arn               = var.oidc_provider_arn
  environment                     = var.environment
  local_account                   = local.account
  approved_drift_policy_arn       = var.approved_drift_policy_arn
  account_id                      = var.account_id
  approved_app_release_policy_arn = var.approved_app_release_policy_arn
  approved_infra_ci_policy_arns   = var.approved_infra_ci_policy_arns
}

module "identity_center" {
  source                       = "../../../modules/identity-center"
  local_sets                   = local.sets
  local_name                   = local.name
  identity_center_instance_arn = var.identity_center_instance_arn
  identity_center_region       = var.identity_center_region
  local_statements             = local.statements
  approved_infra_policy_arn    = var.approved_infra_policy_arn
  account_id                   = var.account_id
  identity_center_groups       = var.identity_center_groups
}
