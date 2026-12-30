variable "account_id" { type = string }

variable "aws_cloudwatch_log_group_flow" { type = any }

variable "aws_iam_role_flow" { type = any }

variable "bucket_prefix" { type = string }

variable "cidr" { type = string }

variable "encryption_monitor" {
  type    = bool
  default = true
}

variable "environment" { type = string }

variable "local_name" { type = any }

variable "local_subnets" { type = any }

variable "nat_count" { type = number }
