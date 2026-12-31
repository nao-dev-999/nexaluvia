variable "account_id" { type = string }

variable "config" { type = any }

variable "key_arn" { type = string }

variable "local_name" { type = any }

variable "network" { type = any }

variable "search_role_arns" { type = set(string) }

variable "search_master_user_arn" { type = string }

variable "search_audit_log_arn" { type = string }
