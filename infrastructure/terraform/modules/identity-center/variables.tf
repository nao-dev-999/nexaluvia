variable "account_id" { type = string }

variable "approved_infra_policy_arn" {
  type    = string
  default = null
}

variable "identity_center_groups" {
  type    = map(string)
  default = {}
}

variable "identity_center_instance_arn" {
  type    = string
  default = null
}

variable "identity_center_region" {
  type    = string
  default = "ap-northeast-1"
}

variable "local_name" { type = any }

variable "local_sets" { type = any }

variable "local_statements" { type = any }
