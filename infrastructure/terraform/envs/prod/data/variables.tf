variable "bucket_prefix" { type = string }

variable "aurora_engine_version" { type = string }

variable "final_snapshot_identifier" { type = string }

variable "cache_user_group_id" { type = string }

variable "distribution_arn" {
  type    = string
  default = null
}

variable "alert_topic_arn" {
  type    = string
  default = null
}

variable "enable_malware_scan" {
  type    = bool
  default = false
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
}

variable "archive_order_months" {
  type    = set(string)
  default = []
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

variable "search_master_user_arn" {
  type        = string
  description = "Dedicated same-account IAM role for OpenSearch security administration."
  validation {
    condition     = can(regex("^arn:aws:iam::[0-9]{12}:role/[A-Za-z0-9+=,.@_/-]+$", var.search_master_user_arn))
    error_message = "Provide an existing IAM role ARN for the OpenSearch security administrator."
  }
}

variable "db_class" {
  type     = string
  nullable = false
}

variable "db_count" {
  type     = number
  nullable = false
  validation {
    condition     = contains([1, 2], var.db_count)
    error_message = "Invalid db_count for this environment."
  }
}

variable "backup_days" {
  type     = number
  nullable = false
  validation {
    condition     = var.backup_days >= 1 && var.backup_days <= 35 && floor(var.backup_days) == var.backup_days
    error_message = "Invalid backup_days for this environment."
  }
}

variable "cache_class" {
  type     = string
  nullable = false
}

variable "cache_count" {
  type     = number
  nullable = false
  validation {
    condition     = contains([1, 2], var.cache_count)
    error_message = "Invalid cache_count for this environment."
  }
}

variable "search_class" {
  type     = string
  nullable = false
}

variable "search_count" {
  type     = number
  nullable = false
  validation {
    condition     = contains([1, 2], var.search_count)
    error_message = "Invalid search_count for this environment."
  }
}

variable "deletion_protection" {
  type     = bool
  nullable = false
  validation {
    condition     = var.deletion_protection
    error_message = "Invalid deletion_protection for this environment."
  }
}
