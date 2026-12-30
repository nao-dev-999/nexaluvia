variable "account_id" { type = string }

variable "aws_apigatewayv2_api_approval" { type = any }

variable "aws_apigatewayv2_route_approval" { type = any }

variable "aws_cloudfront_distribution_main" { type = any }

variable "aws_cloudwatch_event_rule_job_watch" { type = any }

variable "aws_cloudwatch_event_rule_security_event" { type = any }

variable "aws_dynamodb_table_approval" { type = any }

variable "aws_dynamodb_table_job_watch" { type = any }

variable "aws_ecs_cluster_main" { type = any }

variable "aws_iam_role_approval" { type = any }

variable "aws_iam_role_job_scheduler" { type = any }

variable "aws_iam_role_job_watch" { type = any }

variable "aws_iam_role_operator_control" { type = any }

variable "aws_iam_role_screen_maintenance" { type = any }

variable "aws_iam_role_security_event" { type = any }

variable "aws_lb_listener_rule_maintenance" { type = any }

variable "aws_scheduler_schedule_group_job" { type = any }

variable "aws_scheduler_schedule_job" { type = any }

variable "aws_security_group_screen_maintenance" { type = any }

variable "aws_sfn_state_machine_jobnet" { type = any }

variable "aws_sns_topic_alert" { type = any }

variable "bucket_names" { type = map(string) }

variable "config" { type = any }

variable "enable_operator_control" {
  type    = bool
  default = false
}

variable "endpoints" { type = any }

variable "environment" { type = string }

variable "hosts" {
  type = map(string)
  validation {
    condition     = toset(keys(var.hosts)) == toset(["www", "admin", "api"]) && length(distinct(values(var.hosts))) == 3 && alltrue([for h in values(var.hosts) : can(regex("^[A-Za-z0-9.-]+[.][A-Za-z]{2,}$", h)) && !endswith(h, ".test") && !endswith(h, ".example")])
    error_message = "Provide three distinct owned DNS names for www, admin, api; test placeholders cannot be deployed."
  }
}

variable "local_approval_enabled" { type = any }

variable "local_approval_name" { type = any }

variable "local_job_namespace" { type = any }

variable "local_job_schedules" { type = any }

variable "local_job_watch_enabled" { type = any }

variable "local_job_watch_name" { type = any }

variable "local_name" { type = any }

variable "local_operator_name" { type = any }

variable "local_screen_maintenance_enabled" { type = any }

variable "local_screen_maintenance_name" { type = any }

variable "local_security_enabled" { type = any }

variable "local_services" { type = any }

variable "network" { type = any }

variable "ready_aws_iam_role_policy_approval" { type = any }

variable "ready_aws_iam_role_policy_job_watch" { type = any }

variable "ready_aws_iam_role_policy_operator_control" { type = any }

variable "ready_aws_iam_role_policy_screen_maintenance" { type = any }

variable "ready_aws_iam_role_policy_security_event" { type = any }

variable "screen_maintenance_secret_arn" {
  type    = string
  default = null
  validation {
    condition     = var.screen_maintenance_secret_arn == null ? true : can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", var.screen_maintenance_secret_arn))
    error_message = "Use a dedicated maintenance-operator secret ARN."
  }
}

variable "test_job_deadlines" {
  # [planned start minute JST, deadline minute JST, day of month (0 = daily)]
  type    = map(list(number))
  default = {}
  validation {
    condition     = alltrue([for k, v in var.test_job_deadlines : length(v) == 3 && try(v[0] >= 0 && v[0] < 1440 && v[1] >= 0 && v[1] <= 1440 && v[2] >= 0 && v[2] <= 31, false)])
    error_message = "Provide explicit three-value test deadline specifications."
  }
}
