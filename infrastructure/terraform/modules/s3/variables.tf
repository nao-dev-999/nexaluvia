variable "aws_iam_role_replication" { type = any }

variable "bucket_prefix" { type = string }

variable "account_id" { type = string }

variable "aws_iam_role_malware" { type = any }

variable "local_malware_buckets" { type = any }

variable "local_name" { type = string }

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

variable "local_archive_order_expirations" { type = any }

variable "local_replicated_buckets" { type = any }

variable "ready_aws_iam_role_policy_replication" { type = any }

variable "replica_key_arn" {
  type    = string
  default = null
}
