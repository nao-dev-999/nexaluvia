variable "replica_key_arn" {
  type    = string
  default = null
}

variable "archive_order_months" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for m in var.archive_order_months : can(regex("^[0-9]{4}-(0[1-9]|1[0-2])$", m))]) && length(var.archive_order_months) <= 900
    error_message = "Specify actual imported order months as YYYY-MM (up to 900)."
  }
}

variable "environment" { type = string }

variable "config" { type = any }

variable "network" { type = any }

variable "key_arn" { type = string }

variable "account_id" { type = string }

variable "bucket_prefix" { type = string }

variable "aurora_engine_version" {
  type = string
  validation {
    condition     = can(regex("^17[.]", var.aurora_engine_version))
    error_message = "Use an available Aurora PostgreSQL 17 minor version."
  }
}

variable "final_snapshot_identifier" { type = string }

variable "cache_user_group_id" { type = string }

variable "search_role_arns" { type = set(string) }

variable "enable_malware_scan" {
  type    = bool
  default = false
}

variable "alert_topic_arn" {
  type    = string
  default = null
}

variable "distribution_arn" {
  type    = string
  default = null
  validation {
    condition     = var.distribution_arn == null || can(regex("^arn:aws:cloudfront::[0-9]{12}:distribution/[A-Z0-9]+$", var.distribution_arn))
    error_message = "Provide the exact CloudFront distribution ARN after the app state is created."
  }
}

variable "db_rotation" {
  type = object({
    layer_arn = optional(string)
    targets = optional(map(object({
      secret_arn = string
      username   = string
      dbname     = string
    })), {})
  })
  default = {}
  validation {
    condition = alltrue([for k, v in var.db_rotation.targets :
      contains(["api", "batch", "migration", "readonly"], k) && v.username == "ec_${k}" &&
      can(regex("^[a-zA-Z0-9_]+$", v.dbname)) && can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", v.secret_arn))
    ]) && (length(var.db_rotation.targets) == 0 || var.db_rotation.layer_arn != null)
    error_message = "Only approved ec_* accounts and exact Tokyo secret ARNs are allowed; specify the tested psycopg/RDS CA Lambda layer."
  }
}

variable "search_master_user_arn" {
  type        = string
  description = "Dedicated same-account IAM role for OpenSearch security administration."
  validation {
    condition     = can(regex("^arn:aws:iam::[0-9]{12}:role/[A-Za-z0-9+=,.@_/-]+$", var.search_master_user_arn))
    error_message = "Provide an existing IAM role ARN for the OpenSearch security administrator."
  }
}
