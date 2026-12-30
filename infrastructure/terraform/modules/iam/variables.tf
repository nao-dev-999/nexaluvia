variable "account_id" { type = string }

variable "environment" { type = string }

variable "key_arn" { type = string }

variable "local_buckets" { type = any }

variable "local_name" { type = any }

variable "local_repository_arns" { type = any }

variable "local_services" { type = any }

variable "local_trust" { type = any }

variable "mfa_key_arn" { type = string }

variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
  validation {
    condition     = alltrue([for k, a in var.runtime_db_secret_arns : contains(["api", "batch", "migration"], k) && can(regex("^arn:aws:secretsmanager:", a))])
    error_message = "Specify only the exact database secret ARNs for API, batch and migration."
  }
}

variable "secret_arns" {
  type    = map(map(string))
  default = {}
}
