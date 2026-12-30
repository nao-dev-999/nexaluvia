module "network" {
  dns_resolver       = var.dns_resolver
  account_id         = var.account_id
  vpn                = var.vpn
  encryption_monitor = var.encryption_monitor
  bucket_prefix      = var.bucket_prefix
  source             = "../../_shared/network"
  environment        = local.environment
  cidr               = module.profile.config.cidr
  nat_count          = module.profile.config.nat_count
  office_cidrs       = var.office_cidrs
  sftp_cidrs         = var.sftp_cidrs
  cloudfront_sg_id   = var.cloudfront_sg_id
}

module "keys" {
  account_id  = var.account_id
  providers   = { aws = aws, aws.osaka = aws.osaka }
  source      = "../../_shared/keys"
  environment = local.environment
}

module "identity" {
  bucket_prefix          = var.bucket_prefix
  mfa_key_arn            = module.keys.keys.mfa
  runtime_db_secret_arns = var.runtime_db_secret_arns
  source                 = "../../_shared/identity"
  environment            = local.environment
  account_id             = var.account_id
  key_arn                = module.keys.keys.data
  secret_arns            = var.secret_arns
}

module "audit" {
  count         = var.enable_account_audit && contains(["dev", "prod"], local.environment) ? 1 : 0
  source        = "../../_shared/audit"
  environment   = local.environment
  account_id    = var.account_id
  bucket_prefix = var.bucket_prefix
}

module "managed_secrets" {
  source               = "../../_shared/secrets"
  environment          = local.environment
  names                = var.managed_secret_names
  key_arn              = module.keys.keys.data
  replica_key_arn      = try(module.keys.replica_keys.data, null)
  rotation_lambda_arns = var.rotation_lambda_arns
}

resource "aws_ecr_replication_configuration" "osaka" {
  count = var.enable_ecr_replication ? 1 : 0
  replication_configuration {
    rule {
      destination {
        region      = "ap-northeast-3"
        registry_id = var.account_id
      }
      repository_filter {
        filter      = "ec-"
        filter_type = "PREFIX_MATCH"
      }
    }
  }
}

module "access" {
  source                          = "../../_shared/access"
  environment                     = local.environment
  account_id                      = var.account_id
  identity_center_instance_arn    = var.operator_access.identity_center_instance_arn
  identity_center_region          = var.operator_access.identity_center_region
  identity_center_groups          = var.operator_access.identity_center_groups
  approved_infra_policy_arn       = var.operator_access.approved_infra_policy_arn
  approved_drift_policy_arn       = var.operator_access.approved_drift_policy_arn
  approved_app_release_policy_arn = var.operator_access.approved_app_release_policy_arn
  approved_infra_ci_policy_arns   = var.operator_access.approved_infra_ci_policy_arns
  oidc_provider_arn               = var.operator_access.oidc_provider_arn
  enable_release_roles            = var.operator_access.enable_release_roles
  db_operator_secret_arns         = var.operator_access.db_operator_secret_arns
  data_key_arn                    = module.keys.keys.data
}

module "cost" {
  source             = "../../_shared/cost"
  providers          = { aws = aws.global }
  environment        = local.environment
  anomaly_enabled    = var.cost_monitor.anomaly_enabled
  monthly_budget_usd = var.cost_monitor.monthly_budget_usd
  emails             = var.cost_monitor.emails
}
