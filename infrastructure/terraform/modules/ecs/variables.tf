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
