variable "aurora_engine_version" {
  type = string
  validation {
    condition     = can(regex("^17[.]", var.aurora_engine_version))
    error_message = "Use an available Aurora PostgreSQL 17 minor version."
  }
}

variable "aws_iam_role_rds_monitor" { type = any }

variable "config" { type = any }

variable "final_snapshot_identifier" { type = string }

variable "key_arn" { type = string }

variable "local_name" { type = any }

variable "network" { type = any }

variable "ready_aws_cloudwatch_log_group_postgresql" { type = any }
