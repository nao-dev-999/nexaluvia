variable "account_id" { type = string }

variable "aws_cloudwatch_log_group_rotation" { type = any }

variable "aws_s3_bucket_main" { type = any }

variable "aws_s3_bucket_replica" { type = any }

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
  validation {
    condition = alltrue([for k, v in var.db_rotation.targets :
      contains(["api", "batch", "migration", "readonly"], k) && v.username == "ec_${k}" &&
      can(regex("^[a-zA-Z0-9_]+$", v.dbname)) && can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", v.secret_arn))
    ]) && (length(var.db_rotation.targets) == 0 || var.db_rotation.layer_arn != null)
    error_message = "Only approved ec_* accounts and exact Tokyo secret ARNs are allowed; specify the tested psycopg/RDS CA Lambda layer."
  }
}

variable "distribution_arn" {
  type    = string
  default = null
  validation {
    condition     = var.distribution_arn == null || can(regex("^arn:aws:cloudfront::[0-9]{12}:distribution/[A-Z0-9]+$", var.distribution_arn))
    error_message = "Provide the exact CloudFront distribution ARN after the app state is created."
  }
}

variable "environment" { type = string }

variable "key_arn" { type = string }

variable "local_malware_buckets" { type = any }

variable "local_malware_rule_arn" { type = any }

variable "local_name" { type = any }

variable "local_replicated_buckets" { type = any }

variable "replica_key_arn" {
  type    = string
  default = null
}
