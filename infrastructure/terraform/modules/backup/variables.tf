variable "aws_iam_role_backup" { type = any }

variable "aws_rds_cluster_main" { type = any }

variable "environment" { type = string }

variable "key_arn" { type = string }

variable "local_name" { type = any }

variable "ready_aws_iam_role_policy_attachment_backup" { type = any }

variable "replica_key_arn" {
  type    = string
  default = null
}
