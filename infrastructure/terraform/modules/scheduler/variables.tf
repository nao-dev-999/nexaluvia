variable "aws_iam_role_job_scheduler" { type = any }

variable "aws_iam_role_scheduler" { type = any }

variable "aws_sfn_state_machine_jobnet" { type = any }

variable "aws_sqs_queue_job_dlq" { type = any }

variable "enable_job_schedules" {
  type    = bool
  default = false
}

variable "enable_shutdown_schedule" {
  type    = bool
  default = false
}

variable "environment" { type = string }

variable "local_job_schedules" { type = any }

variable "local_name" { type = any }

variable "local_scheduled" { type = any }

variable "local_schedules" { type = any }

variable "ready_aws_iam_role_policy_job_scheduler" { type = any }

variable "ready_aws_iam_role_policy_scheduler" { type = any }
