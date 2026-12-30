variable "aws_acm_certificate_alb" { type = any }

variable "aws_acm_certificate_edge" { type = any }

variable "aws_cloudfront_distribution_main" { type = any }

variable "aws_ecs_cluster_main" { type = any }

variable "aws_ecs_service_main" { type = any }

variable "aws_lb_main" { type = any }

variable "aws_sfn_state_machine_jobnet" { type = any }

variable "aws_sns_topic_alert" { type = any }

variable "aws_sns_topic_edge_alert" { type = any }

variable "aws_sns_topic_singapore_canary" { type = any }

variable "aws_sqs_queue_job_dlq" { type = any }

variable "aws_synthetics_canary_main" { type = any }

variable "aws_synthetics_canary_singapore" { type = any }

variable "browser_error_threshold" {
  type    = number
  default = null
}

variable "bucket_names" { type = map(string) }

variable "config" { type = any }

variable "data_key_arn" { type = string }

variable "enable_edge_s3_logs" {
  type    = bool
  default = false
}

variable "enable_operator_control" {
  type    = bool
  default = false
}

variable "environment" { type = string }

variable "local_active_services" { type = any }

variable "local_app_errors" { type = any }

variable "local_approval_enabled" { type = any }

variable "local_approval_name" { type = any }

variable "local_availability_groups" { type = any }

variable "local_business_enabled" { type = any }

variable "local_business_filters" { type = any }

variable "local_canaries" { type = any }

variable "local_dashboard_widgets" { type = any }

variable "local_deploy_responses" { type = any }

variable "local_deployment_targets" { type = any }

variable "local_firelens_enabled" { type = any }

variable "local_guardduty_alert_enabled" { type = any }

variable "local_high_topic_arn" { type = any }

variable "local_job_namespace" { type = any }

variable "local_job_schedules" { type = any }

variable "local_job_watch_enabled" { type = any }

variable "local_job_watch_name" { type = any }

variable "local_job_workflows" { type = any }

variable "local_jobs" { type = any }

variable "local_log_groups" { type = any }

variable "local_log_types" { type = any }

variable "local_name" { type = any }

variable "local_operator_name" { type = any }

variable "local_screen_maintenance_enabled" { type = any }

variable "local_screen_maintenance_name" { type = any }

variable "local_security_enabled" { type = any }

variable "local_services" { type = any }

variable "local_utilization_warnings" { type = any }

variable "vpn_id" {
  type    = string
  default = null
}
