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
    targets   = optional(map(object({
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

variable "load_test" {
  type    = bool
  default = false
}

variable "state_bucket" {
  type = string
}
