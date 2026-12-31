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

variable "secret_arns" {
  type    = map(map(string))
  default = {}
}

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

variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
}

variable "enable_account_audit" {
  type    = bool
  default = false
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

variable "dns_resolver" {
  type = object({
    inbound_enabled = optional(bool, false)
    forward_domains = optional(set(string), [])
    office_dns_ips  = optional(set(string), [])
  })
  default = {}
}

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

variable "cost_monitor" {
  type = object({
    anomaly_enabled    = optional(bool, false)
    monthly_budget_usd = optional(number)
    emails             = optional(set(string), [])
  })
  default = {}
}

variable "account_id" {
  type = string
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "AWS account ID must be 12 digits."
  }
}

variable "state_bucket" {
  type = string
}

# Cross-account image read only, for the approved production release role.
# Repositories are precreated in both accounts; Skopeo preserves the image digest.
variable "release_prod_account_id" {
  type    = string
  default = null
  validation {
    condition     = var.release_prod_account_id == null || can(regex("^[0-9]{12}$", var.release_prod_account_id))
    error_message = "Provide a twelve-digit production AWS account ID."
  }
}

variable "cidr" {
  type     = string
  nullable = false
  validation {
    condition     = can(cidrnetmask(var.cidr)) && try(tonumber(split("/", var.cidr)[1]) == 16, false)
    error_message = "Invalid cidr for this environment."
  }
}

variable "nat_count" {
  type     = number
  nullable = false
  validation {
    condition     = contains([1, 2], var.nat_count)
    error_message = "Invalid nat_count for this environment."
  }
}
