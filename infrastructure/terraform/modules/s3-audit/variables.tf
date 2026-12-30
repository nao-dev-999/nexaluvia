variable "account_id" { type = string }

variable "aws_kms_key_audit" { type = any }

variable "bucket_prefix" { type = string }

variable "environment" { type = string }

variable "local_bucket_arn" { type = any }

variable "local_trail_arn" { type = any }
