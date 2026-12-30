variable "account_id" { type = string }

variable "approved_app_release_policy_arn" {
  type    = string
  default = null
}

variable "approved_drift_policy_arn" {
  type    = string
  default = null
}

variable "approved_infra_ci_policy_arns" {
  type    = map(string)
  default = {}
  validation {
    condition     = alltrue([for k in keys(var.approved_infra_ci_policy_arns) : contains(["plan", "apply"], k)])
    error_message = "Only plan and apply policy keys are permitted."
  }
}

variable "enable_release_roles" {
  type    = bool
  default = false
}

variable "environment" { type = string }

variable "local_account" { type = any }

variable "local_name" { type = any }

variable "oidc_provider_arn" {
  type    = string
  default = null
}
