variable "account_id" { type = string }

variable "aws_cloudwatch_log_group_workflow" { type = any }

variable "aws_ecs_cluster_main" { type = any }

variable "aws_ecs_task_definition_job" { type = any }

variable "aws_iam_role_workflow" { type = any }

variable "aws_lambda_function_approval" { type = any }

variable "aws_sns_topic_alert" { type = any }

variable "environment" { type = string }

variable "local_approval_enabled" { type = any }

variable "local_approval_name" { type = any }

variable "local_job_workflows" { type = any }

variable "network" { type = any }

variable "ready_aws_iam_role_policy_workflow" { type = any }

variable "ready_aws_iam_role_policy_workflow_approval" { type = any }
