variable "environment" { type = string }

variable "names" { type = set(string) }

variable "key_arn" { type = string }

variable "replica_key_arn" { type = string }

variable "rotation_lambda_arns" { type = map(string) }
