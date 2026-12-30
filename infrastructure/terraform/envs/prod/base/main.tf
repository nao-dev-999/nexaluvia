variable "bucket_prefix" { type = string }
variable "office_cidrs" {
  type = set(string)
  validation {
    condition     = alltrue([for c in var.office_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify approved IPv4 CIDRs, never all addresses."
  }
}
variable "sftp_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.sftp_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify approved SFTP destinations."
  }
}
variable "cloudfront_sg_id" {
  type    = string
  default = null
}
module "network" {
  dns_resolver       = var.dns_resolver
  account_id         = var.account_id
  vpn                = var.vpn
  encryption_monitor = var.encryption_monitor
  bucket_prefix      = var.bucket_prefix
  source             = "../../../modules/network"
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
  source      = "../../../modules/keys"
  environment = local.environment
}
output "network" {
  value = {
    vpc_id      = module.network.vpc_id
    subnets     = module.network.subnets
    entry_cidrs = module.network.entry_cidrs
    app_cidrs   = module.network.app_cidrs
    sg_ids      = module.network.sg_ids
  }
}
output "keys" { value = module.keys.keys }

variable "secret_arns" {
  type    = map(map(string))
  default = {}
}
module "identity" {
  bucket_prefix          = var.bucket_prefix
  mfa_key_arn            = module.keys.keys.mfa
  runtime_db_secret_arns = var.runtime_db_secret_arns
  source                 = "../../../modules/identity"
  environment            = local.environment
  account_id             = var.account_id
  key_arn                = module.keys.keys.data
  secret_arns            = var.secret_arns
}
output "execution_role_arns" { value = module.identity.execution_role_arns }
output "task_role_arns" { value = module.identity.task_role_arns }

variable "vpn" {
  type = object({
    enabled              = optional(bool, false)
    customer_gateway_ip  = optional(string)
    customer_gateway_asn = optional(number)
    office_cidrs         = optional(set(string), [])
    static_routes_only   = optional(bool, false)
  })
  default = {}
}
variable "encryption_monitor" {
  type    = bool
  default = true
}
output "vpn_id" { value = module.network.vpn_id }

output "replica_keys" { value = module.keys.replica_keys }

variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
}

variable "enable_account_audit" {
  type    = bool
  default = false
}
module "audit" {
  count         = var.enable_account_audit && contains(["dev", "prod"], local.environment) ? 1 : 0
  source        = "../../../modules/audit"
  environment   = local.environment
  account_id    = var.account_id
  bucket_prefix = var.bucket_prefix
}
variable "managed_secret_names" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for n in var.managed_secret_names : can(regex("^[A-Za-z0-9/_+=.@-]+$", n))])
    error_message = "Specify secret name suffixes only."
  }
}
variable "rotation_lambda_arns" {
  type    = map(string)
  default = {}
}
module "managed_secrets" {
  source               = "../../../modules/secrets"
  environment          = local.environment
  names                = var.managed_secret_names
  key_arn              = module.keys.keys.data
  replica_key_arn      = try(module.keys.replica_keys.data, null)
  rotation_lambda_arns = var.rotation_lambda_arns
}
output "managed_secret_arns" { value = module.managed_secrets.arns }

variable "enable_ecr_replication" {
  type    = bool
  default = false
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

variable "dns_resolver" {
  type = object({
    inbound_enabled = optional(bool, false)
    forward_domains = optional(set(string), [])
    office_dns_ips  = optional(set(string), [])
  })
  default = {}
}
output "resolver_inbound_ips" { value = module.network.resolver_inbound_ips }
output "vpn_tunnel_ips" { value = module.network.vpn_tunnel_ips }

variable "operator_access" {
  type = object({
    identity_center_instance_arn    = optional(string)
    identity_center_region          = optional(string, "ap-northeast-1")
    identity_center_groups          = optional(map(string), {})
    approved_infra_policy_arn       = optional(string)
    approved_drift_policy_arn       = optional(string)
    approved_app_release_policy_arn = optional(string)
    approved_infra_ci_policy_arns   = optional(map(string), {})
    oidc_provider_arn               = optional(string)
    enable_release_roles            = optional(bool, false)
    db_operator_secret_arns         = optional(set(string), [])
  })
  default = {}
}
module "access" {
  source                          = "../../../modules/access"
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
output "release_role_arns" { value = module.access.release_role_arns }

variable "cost_monitor" {
  type = object({
    anomaly_enabled    = optional(bool, false)
    monthly_budget_usd = optional(number)
    emails             = optional(set(string), [])
  })
  default = {}
}
module "cost" {
  source             = "../../../modules/cost"
  providers          = { aws = aws.global }
  environment        = local.environment
  anomaly_enabled    = var.cost_monitor.anomaly_enabled
  monthly_budget_usd = var.cost_monitor.monthly_budget_usd
  emails             = var.cost_monitor.emails
}

output "drift_role_arn" { value = module.access.drift_role_arn }

output "runtime_db_secret_arns" { value = var.runtime_db_secret_arns }

output "app_release_role_arn" { value = module.access.app_release_role_arn }

output "infra_ci_role_arns" { value = module.access.infra_ci_role_arns }
