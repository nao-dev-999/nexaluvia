variable "account_id" { type = string }

variable "aws_cloudfront_distribution_main" { type = any }

variable "aws_cloudwatch_log_group_approval" { type = any }

variable "aws_cloudwatch_log_group_job_watch" { type = any }

variable "aws_cloudwatch_log_group_operator_control" { type = any }

variable "aws_cloudwatch_log_group_screen_maintenance" { type = any }

variable "aws_cloudwatch_log_group_security_event" { type = any }

variable "aws_dynamodb_table_approval" { type = any }

variable "aws_dynamodb_table_job_watch" { type = any }

variable "aws_ecs_cluster_main" { type = any }

variable "aws_ecs_service_main" { type = any }

variable "aws_kms_key_alert" { type = any }

variable "aws_kms_key_singapore_canary" { type = any }

variable "aws_lambda_function_approval" { type = any }

variable "aws_lb_listener_rule_maintenance" { type = any }

variable "aws_s3_bucket_singapore_canary" { type = any }

variable "aws_scheduler_schedule_group_job" { type = any }

variable "aws_scheduler_schedule_group_shutdown" { type = any }

variable "aws_scheduler_schedule_job" { type = any }

variable "aws_sfn_state_machine_jobnet" { type = any }

variable "aws_sns_topic_alert" { type = any }

variable "aws_sqs_queue_job_dlq" { type = any }

variable "bucket_names" { type = map(string) }

variable "data_key_arn" { type = string }

variable "database_cluster_identifier" { type = string }

variable "enable_operator_control" {
  type    = bool
  default = false
}

variable "environment" { type = string }

variable "execution_role_arns" { type = map(string) }

variable "local_approval_enabled" { type = any }

variable "local_approval_name" { type = any }

variable "local_canaries" { type = any }

variable "local_job_namespace" { type = any }

variable "local_job_schedules" { type = any }

variable "local_job_watch_enabled" { type = any }

variable "local_job_watch_name" { type = any }

variable "local_job_workflows" { type = any }

variable "local_name" { type = any }

variable "local_operator_name" { type = any }

variable "local_scheduled" { type = any }

variable "local_screen_maintenance_enabled" { type = any }

variable "local_screen_maintenance_name" { type = any }

variable "local_security_enabled" { type = any }

variable "local_singapore_canaries" { type = any }

variable "screen_maintenance_secret_arn" {
  type    = string
  default = null
  validation {
    condition     = var.screen_maintenance_secret_arn == null ? true : can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", var.screen_maintenance_secret_arn))
    error_message = "Use a dedicated maintenance-operator secret ARN."
  }
}

variable "task_role_arns" { type = map(string) }
