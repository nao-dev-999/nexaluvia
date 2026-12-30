variable "hosts" { type = map(string) }
variable "office_cidrs" {
  type = set(string)
  validation {
    condition     = length(var.office_cidrs) > 0 && length(var.office_cidrs) <= 3 && alltrue([for c in var.office_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify one to three approved IPv4 CIDRs."
  }
}
variable "images" { type = map(string) }
variable "secret_arns" {
  type    = map(map(string))
  default = {}
}
module "app" {
  enable_api_database           = var.enable_api_database
  screen_maintenance_secret_arn = var.screen_maintenance_secret_arn
  runtime_db_secret_arns        = try(data.terraform_remote_state.base.outputs.runtime_db_secret_arns, {})
  enable_operator_control       = var.enable_operator_control
  enable_work_exec              = var.enable_work_exec
  enable_security_events        = var.enable_security_events
  synthetics                    = var.synthetics
  enable_business_metrics       = var.enable_business_metrics
  login_failure_threshold       = var.login_failure_threshold
  browser_error_threshold       = var.browser_error_threshold
  data_key_arn                  = data.terraform_remote_state.base.outputs.keys.data
  enable_accounting_approval    = var.enable_accounting_approval
  enable_job_watch              = var.enable_job_watch
  test_job_deadlines            = var.test_job_deadlines
  enable_edge_s3_logs           = var.enable_edge_s3_logs
  enable_guardduty_alerts       = var.enable_guardduty_alerts
  vpn_id                        = try(data.terraform_remote_state.base.outputs.vpn_id, null)
  enable_job_schedules          = var.enable_job_schedules
  test_job_cron                 = var.test_job_cron
  publish_dns                   = var.publish_dns
  enable_shutdown_schedule      = var.enable_shutdown_schedule
  database_cluster_identifier   = "ec-${local.environment}"
  alert_emails                  = var.alert_emails
  providers                     = { aws = aws, aws.global = aws.global, aws.singapore = aws.singapore }
  public_zone_id                = var.public_zone_id
  account_id                    = var.account_id
  bucket_names                  = data.terraform_remote_state.data.outputs.bucket_names
  viewer_cidrs                  = var.viewer_cidrs
  webhook_cidrs                 = var.webhook_cidrs
  waf_block                     = var.waf_block
  source                        = "../../../modules/app"
  environment                   = local.environment
  config                        = module.profile.config
  network                       = data.terraform_remote_state.base.outputs.network
  endpoints                     = data.terraform_remote_state.data.outputs.endpoints
  hosts                         = var.hosts
  office_cidrs                  = var.office_cidrs
  images                        = var.images
  execution_role_arns           = data.terraform_remote_state.base.outputs.execution_role_arns
  task_role_arns                = data.terraform_remote_state.base.outputs.task_role_arns
  secret_arns                   = var.secret_arns
}
output "alb_arn" { value = module.app.alb_arn }
output "alb_dns_name" { value = module.app.alb_dns_name }
output "cluster_name" { value = module.app.cluster_name }

variable "public_zone_id" { type = string }
variable "viewer_cidrs" {
  type    = set(string)
  default = []
}
variable "webhook_cidrs" {
  type    = set(string)
  default = []
}
variable "waf_block" {
  type    = bool
  default = false
}
output "distribution_arn" { value = module.app.distribution_arn }
output "distribution_id" { value = module.app.distribution_id }

variable "alert_emails" {
  type    = set(string)
  default = []
}

variable "enable_shutdown_schedule" {
  type    = bool
  default = false
}
output "job_task_definition_arns" { value = module.app.job_task_definition_arns }

variable "publish_dns" {
  type    = bool
  default = false
}

output "alert_topic_arn" { value = module.app.alert_topic_arn }

variable "enable_job_schedules" {
  type    = bool
  default = false
}
variable "test_job_cron" {
  type    = map(string)
  default = {}
}
output "jobnet_arns" { value = module.app.jobnet_arns }

variable "enable_edge_s3_logs" {
  type    = bool
  default = false
}

variable "enable_guardduty_alerts" {
  type    = bool
  default = false
}

variable "enable_job_watch" {
  type    = bool
  default = false
}
variable "test_job_deadlines" {
  type    = map(list(number))
  default = {}
}

variable "enable_accounting_approval" {
  type    = bool
  default = false
}
output "accounting_approval" { value = module.app.accounting_approval }

variable "enable_business_metrics" {
  type    = bool
  default = false
}
variable "login_failure_threshold" {
  type    = number
  default = null
}
variable "browser_error_threshold" {
  type    = number
  default = null
}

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
}

variable "enable_security_events" {
  type    = bool
  default = false
}

variable "enable_operator_control" {
  type    = bool
  default = false
}
output "operator_control_arn" { value = module.app.operator_control_arn }

variable "enable_work_exec" {
  type    = bool
  default = false
}
output "work_exec" { value = module.app.work_exec }

output "alert_high_topic_arn" { value = module.app.alert_high_topic_arn }

output "release_context" { value = module.app.release_context }

variable "enable_api_database" {
  type    = bool
  default = false
}
variable "screen_maintenance_secret_arn" {
  type    = string
  default = null
}
output "screen_maintenance_arn" { value = module.app.screen_maintenance_arn }
