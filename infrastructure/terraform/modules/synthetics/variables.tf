variable "aws_iam_role_singapore_canary" { type = any }

variable "aws_iam_role_synthetics" { type = any }

variable "aws_s3_bucket_singapore_canary" { type = any }

variable "bucket_names" { type = map(string) }

variable "environment" { type = string }

variable "local_canaries" { type = any }

variable "local_singapore_canaries" { type = any }

variable "network" { type = any }

variable "ready_aws_iam_role_policy_singapore_canary" { type = any }

variable "ready_aws_iam_role_policy_synthetics" { type = any }

variable "ready_aws_route53_record_private" { type = any }

variable "ready_aws_s3_bucket_policy_singapore_canary" { type = any }

variable "ready_aws_s3_bucket_public_access_block_singapore_canary" { type = any }

variable "ready_aws_s3_bucket_server_side_encryption_configuration_singapore_canary" { type = any }

variable "synthetics" {
  type = object({
    enabled           = optional(bool, false)
    singapore_enabled = optional(bool, false)
    top_text          = optional(string, "")
    product_path      = optional(string, "")
    product_text      = optional(string, "")
    admin_text        = optional(string, "")
    runtime           = optional(string, "syn-nodejs-5.4")
  })
  default = {}
  validation {
    condition = (!var.synthetics.singapore_enabled || var.synthetics.enabled) && (!var.synthetics.enabled || (
      length(var.synthetics.top_text) > 0 && length(var.synthetics.product_text) > 0 &&
      can(regex("^/[A-Za-z0-9/_-]+$", var.synthetics.product_path)) && length(var.synthetics.admin_text) > 0
    ))
    error_message = "Enabled canaries require approved public product path and fixed text for all three pages."
  }
}
