variable "enable_job_schedules" {
  type    = bool
  default = false
}
variable "test_job_cron" {
  type    = map(string)
  default = {}
  validation {
    condition     = alltrue([for k, v in var.test_job_cron : can(regex("^(0[1-9]|1[0-2])$", k)) && can(regex("^cron\\(", v))])
    error_message = "Specify approved test jobnet cron expressions by two-digit JN number."
  }
}
locals {
  job_cron      = jsondecode(file("${path.module}/jobs/schedules.json"))
  job_workflows = contains(keys(local.jobs), "batch") ? toset(concat(keys(local.job_cron), ["90"])) : toset([])
  job_schedules = var.environment == "dev" || !contains(keys(local.jobs), "batch") ? {} : (
    var.environment == "test" ? var.test_job_cron : local.job_cron
  )
}
resource "aws_cloudwatch_log_group" "workflow" {
  for_each          = local.job_workflows
  name              = "/aws/vendedlogs/states/${var.environment}-jn-${each.key}"
  retention_in_days = 14
}
resource "aws_iam_role" "workflow" {
  count = length(local.job_workflows) > 0 ? 1 : 0
  name  = "${local.name}-jobs"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Service = "states.amazonaws.com" }, Action = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = "arn:aws:states:ap-northeast-1:${var.account_id}:stateMachine:${var.environment}-jn-*" } }
    }]
  })
}
resource "aws_iam_role_policy" "workflow" {
  count = length(local.job_workflows) > 0 ? 1 : 0
  role  = aws_iam_role.workflow[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:RunTask"], Resource = "arn:aws:ecs:ap-northeast-1:${var.account_id}:task-definition/${local.name}-batch:*", Condition = { ArnEquals = { "ecs:cluster" = aws_ecs_cluster.main.arn } } },
      { Effect = "Allow", Action = ["ecs:StopTask", "ecs:DescribeTasks"], Resource = "arn:aws:ecs:ap-northeast-1:${var.account_id}:task/${aws_ecs_cluster.main.name}/*" },
      { Effect = "Allow", Action = ["iam:PassRole"], Resource = [var.execution_role_arns["batch"], var.task_role_arns["batch"]], Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } } },
      { Effect = "Allow", Action = ["events:PutTargets", "events:PutRule", "events:DescribeRule"], Resource = "arn:aws:events:ap-northeast-1:${var.account_id}:rule/StepFunctionsGetEventsForECSTaskRule" },
      { Effect = "Allow", Action = ["sns:Publish"], Resource = aws_sns_topic.alert.arn },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = aws_kms_key.alert.arn },
      { Effect = "Allow", Action = ["logs:CreateLogDelivery", "logs:GetLogDelivery", "logs:UpdateLogDelivery", "logs:DeleteLogDelivery", "logs:ListLogDeliveries", "logs:PutResourcePolicy", "logs:DescribeResourcePolicies", "logs:DescribeLogGroups"], Resource = "*" }
    ]
  })
}
resource "aws_sfn_state_machine" "jobnet" {
  for_each = local.job_workflows
  name     = "${var.environment}-jn-${each.key}"
  role_arn = aws_iam_role.workflow[0].arn
  type     = "STANDARD"
  definition = templatefile("${path.module}/jobs/jn-${each.key}.json.tftpl", {
    cluster_arn         = aws_ecs_cluster.main.arn
    batch_task          = aws_ecs_task_definition.job["batch"].arn
    subnets_json        = jsonencode(var.network.subnets.app)
    batch_sg            = var.network.sg_ids.batch
    alert_topic         = aws_sns_topic.alert.arn
    approval_enabled    = tostring(local.approval_enabled)
    approval_lambda_arn = try(aws_lambda_function.approval[0].arn, "arn:aws:lambda:ap-northeast-1:${var.account_id}:function:${local.approval_name}")
  })
  logging_configuration {
    log_destination        = "${aws_cloudwatch_log_group.workflow[each.key].arn}:*"
    include_execution_data = false
    level                  = "ERROR"
  }
  depends_on = [aws_iam_role_policy.workflow, aws_iam_role_policy.workflow_approval]
}
resource "aws_sqs_queue" "job_dlq" {
  count                     = length(local.job_schedules) > 0 ? 1 : 0
  name                      = "${local.name}-job-dlq"
  sqs_managed_sse_enabled   = true
  message_retention_seconds = 1209600
}
resource "aws_scheduler_schedule_group" "job" {
  count = length(local.job_schedules) > 0 ? 1 : 0
  name  = "${local.name}-jobs"
}
resource "aws_iam_role" "job_scheduler" {
  count = length(local.job_schedules) > 0 ? 1 : 0
  name  = "${local.name}-job-scheduler"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Service = "scheduler.amazonaws.com" }, Action = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnEquals = { "aws:SourceArn" = aws_scheduler_schedule_group.job[0].arn } }
    }]
  })
}
resource "aws_iam_role_policy" "job_scheduler" {
  count = length(local.job_schedules) > 0 ? 1 : 0
  role  = aws_iam_role.job_scheduler[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["states:StartExecution"], Resource = [for k in keys(local.job_schedules) : aws_sfn_state_machine.jobnet[k].arn] },
      { Effect = "Allow", Action = ["sqs:SendMessage"], Resource = aws_sqs_queue.job_dlq[0].arn }
    ]
  })
}
resource "aws_scheduler_schedule" "job" {
  for_each                     = local.job_schedules
  name                         = "${var.environment}-jn-${each.key}"
  group_name                   = aws_scheduler_schedule_group.job[0].name
  state                        = var.enable_job_schedules ? "ENABLED" : "DISABLED"
  schedule_expression          = each.value
  schedule_expression_timezone = "Asia/Tokyo"
  flexible_time_window { mode = "OFF" }
  target {
    arn      = aws_sfn_state_machine.jobnet[each.key].arn
    role_arn = aws_iam_role.job_scheduler[0].arn
    input    = jsonencode({ scheduled_at = "<aws.scheduler.scheduled-time>" })
    dead_letter_config { arn = aws_sqs_queue.job_dlq[0].arn }
    retry_policy {
      maximum_event_age_in_seconds = 300
      maximum_retry_attempts       = 2
    }
  }
  depends_on = [aws_iam_role_policy.job_scheduler]
}
resource "aws_cloudwatch_metric_alarm" "job_dlq" {
  count               = length(local.job_schedules) > 0 ? 1 : 0
  alarm_name          = "${local.name}-job-dlq"
  namespace           = "AWS/SQS"
  metric_name         = "ApproximateNumberOfMessagesVisible"
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { QueueName = aws_sqs_queue.job_dlq[0].name }
  alarm_actions       = [local.high_topic_arn]
}
resource "aws_cloudwatch_metric_alarm" "job_failure" {
  for_each            = aws_sfn_state_machine.jobnet
  alarm_name          = "${var.environment}-jn-${each.key}-failed"
  namespace           = "AWS/States"
  metric_name         = "ExecutionsFailed"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { StateMachineArn = each.value.arn }
  alarm_actions       = [local.high_topic_arn]
}
output "jobnet_arns" { value = { for k, v in aws_sfn_state_machine.jobnet : k => v.arn } }
