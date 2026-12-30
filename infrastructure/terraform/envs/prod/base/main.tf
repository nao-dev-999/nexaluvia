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
