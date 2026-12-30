variable "aws_iam_role_replication" { type = any }

variable "bucket_prefix" { type = string }

variable "data_aws_iam_policy_document_bucket" { type = any }

variable "environment" { type = string }

variable "key_arn" { type = string }

variable "local_archive_order_expirations" { type = any }

variable "local_replicated_buckets" { type = any }

variable "ready_aws_iam_role_policy_replication" { type = any }

variable "replica_key_arn" {
  type    = string
  default = null
}
