variable "aws_cloudwatch_metric_alarm_deploy_5xx" { type = any }

variable "aws_cloudwatch_metric_alarm_deploy_slow" { type = any }

variable "aws_iam_role_deploy" { type = any }

variable "aws_lb_listener_rule_api" { type = any }

variable "aws_lb_listener_rule_webhook" { type = any }

variable "aws_lb_listener_rule_www" { type = any }

variable "aws_lb_target_group_alternate" { type = any }

variable "aws_lb_target_group_main" { type = any }

variable "bucket_names" { type = map(string) }

variable "config" { type = any }

variable "data_key_arn" { type = string }

variable "enable_api_database" {
  type    = bool
  default = false
}

variable "endpoints" { type = any }

variable "environment" { type = string }

variable "execution_role_arns" { type = map(string) }

variable "images" {
  type = map(string)
  validation {
    condition     = alltrue([for k in ["www", "admin", "api"] : can(regex("@sha256:[a-f0-9]{64}$", var.images[k]))]) && alltrue([for image in values(var.images) : can(regex("@sha256:[a-f0-9]{64}$", image))])
    error_message = "Each application image must be pinned by its SHA-256 digest."
  }
}

variable "local_app_log_configuration" { type = any }

variable "local_jobs" { type = any }

variable "local_name" { type = any }

variable "local_router_definitions" { type = any }

variable "local_screen_maintenance_enabled" { type = any }

variable "local_services" { type = any }

variable "local_work_exec_enabled" { type = any }

variable "network" { type = any }

variable "office_cidrs" { type = set(string) }

variable "ready_aws_cloudwatch_log_group_classified" { type = any }

variable "ready_aws_iam_role_policy_attachment_deploy" { type = any }

variable "ready_aws_lb_listener_rule_admin" { type = any }

variable "ready_aws_lb_listener_rule_api" { type = any }

variable "ready_aws_lb_listener_rule_webhook" { type = any }

variable "ready_aws_lb_listener_rule_www" { type = any }

variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
}

# Only non-secret deployment metadata; the app root owns task revisions and images.

variable "secret_arns" {
  type    = map(map(string))
  default = {}
}

variable "task_role_arns" { type = map(string) }

variable "checkout" {
  description = "Non-secret checkout configuration; postal codes/prefixes are strings to preserve leading zeros."
  type        = object({
    standard_fee            = optional(number, 550)
    remote_fee              = optional(number, 1100)
    free_threshold          = optional(number, 5000)
    tax_rate                = optional(number, 10)
    okinawa_postal_prefixes = optional(list(string), ["900", "901", "902", "903", "904", "905", "906", "907"])
    remote_postal_prefixes  = optional(list(string), [])
  })
  default = {}
  validation {
    condition = alltrue([
      for amount in [var.checkout.standard_fee, var.checkout.remote_fee, var.checkout.free_threshold] :
      amount >= 0 && amount <= 2147483647 && floor(amount) == amount
    ]) && var.checkout.tax_rate >= 0 && var.checkout.tax_rate <= 100 && floor(var.checkout.tax_rate) == var.checkout.tax_rate
    error_message = "Checkout amounts and tax rate must be nonnegative integers within the supported range."
  }
  validation {
    condition = length(var.checkout.okinawa_postal_prefixes) > 0 && alltrue([
      for prefix in concat(var.checkout.okinawa_postal_prefixes, var.checkout.remote_postal_prefixes) :
      can(regex("^[0-9]{1,7}$", prefix))
    ])
    error_message = "Postal prefixes must be 1 to 7 digits, including at least one Okinawa prefix."
  }
}
