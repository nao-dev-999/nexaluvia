variable "account_id" { type = string }

variable "alert_emails" {
  type    = set(string)
  default = []
}

variable "aws_kms_key_alert" { type = any }

variable "aws_kms_key_edge_alert" { type = any }

variable "aws_kms_key_singapore_canary" { type = any }

variable "environment" { type = string }

variable "local_name" { type = any }

variable "local_singapore_enabled" { type = any }

variable "local_singapore_topic" { type = any }
