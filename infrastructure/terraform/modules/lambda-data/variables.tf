variable "account_id" { type = string }

variable "aws_iam_role_rotation" { type = any }

variable "aws_rds_cluster_main" { type = any }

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

variable "environment" { type = string }

variable "local_name" { type = any }

variable "network" { type = any }

variable "ready_aws_iam_role_policy_rotation" { type = any }
