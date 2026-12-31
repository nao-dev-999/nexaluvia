variable "environment" { type = string }

variable "account_id" { type = string }

variable "identity_center_instance_arn" {
  type    = string
  default = null
}

variable "identity_center_region" {
  type    = string
  default = "ap-northeast-1"
}

variable "identity_center_groups" {
  type    = map(string)
  default = {}
}

variable "approved_infra_policy_arn" {
  type    = string
  default = null
}

variable "oidc_provider_arn" {
  type    = string
  default = null
}

variable "enable_release_roles" {
  type    = bool
  default = false
}

variable "data_key_arn" { type = string }

variable "db_operator_secret_arns" {
  type    = set(string)
  default = []
}

variable "approved_drift_policy_arn" {
  type    = string
  default = null
}

variable "approved_app_release_policy_arn" {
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
