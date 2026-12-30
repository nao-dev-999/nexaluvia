variable "account_id" { type = string }

variable "aws_kms_key_audit" { type = any }

variable "aws_s3_bucket_audit" { type = any }

variable "bucket_prefix" { type = string }

variable "environment" { type = string }

variable "local_name" { type = any }

variable "ready_aws_s3_bucket_ownership_controls_audit" { type = any }

variable "ready_aws_s3_bucket_policy_audit" { type = any }

variable "ready_aws_s3_bucket_server_side_encryption_configuration_audit" { type = any }
