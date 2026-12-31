variable "aws_cloudwatch_log_group_waf" { type = any }

variable "bucket_names" { type = map(string) }

variable "enable_edge_s3_logs" {
  type    = bool
  default = false
}

variable "environment" { type = string }

variable "local_name" { type = any }

variable "viewer_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.viewer_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify approved public IPv4 addresses."
  }
}

variable "waf_block" {
  type    = bool
  default = false
}

variable "webhook_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.webhook_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify payment provider IPv4 addresses only."
  }
}
