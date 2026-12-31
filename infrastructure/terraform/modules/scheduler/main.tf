resource "aws_scheduler_schedule_group" "job" {
  count = length(var.local_job_schedules) > 0 ? 1 : 0
  name  = "${var.local_name}-jobs"
}

resource "terraform_data" "ready_aws_scheduler_schedule_job" {
  input = [var.ready_aws_iam_role_policy_job_scheduler]
}

resource "aws_scheduler_schedule" "job" {
  for_each                     = var.local_job_schedules
  name                         = "${var.environment}-jn-${each.key}"
  group_name                   = aws_scheduler_schedule_group.job[0].name
  state                        = var.enable_job_schedules ? "ENABLED" : "DISABLED"
  schedule_expression          = each.value
  schedule_expression_timezone = "Asia/Tokyo"
  flexible_time_window { mode = "OFF" }
  target {
    arn      = var.aws_sfn_state_machine_jobnet[each.key].arn
    role_arn = var.aws_iam_role_job_scheduler[0].arn
    input    = jsonencode({ scheduled_at = "<aws.scheduler.scheduled-time>" })
    dead_letter_config { arn = var.aws_sqs_queue_job_dlq[0].arn }
    retry_policy {
      maximum_event_age_in_seconds = 300
      maximum_retry_attempts       = 2
    }
  }
  depends_on = [terraform_data.ready_aws_scheduler_schedule_job]
}

resource "aws_scheduler_schedule_group" "shutdown" {
  count = var.local_scheduled ? 1 : 0
  name  = "${var.local_name}-shutdown"
}

resource "terraform_data" "ready_aws_scheduler_schedule_shutdown" {
  input = [var.ready_aws_iam_role_policy_scheduler]
}

resource "aws_scheduler_schedule" "shutdown" {
  for_each                     = var.local_scheduled ? var.local_schedules : {}
  name                         = "${var.local_name}-${each.key}"
  group_name                   = aws_scheduler_schedule_group.shutdown[0].name
  state                        = var.enable_shutdown_schedule ? "ENABLED" : "DISABLED"
  schedule_expression          = each.value.cron
  schedule_expression_timezone = "Asia/Tokyo"
  flexible_time_window { mode = "OFF" }
  target {
    arn      = each.value.arn
    role_arn = var.aws_iam_role_scheduler[0].arn
    input    = each.value.input
    retry_policy {
      maximum_retry_attempts       = 1
      maximum_event_age_in_seconds = 300
    }
  }
  depends_on = [terraform_data.ready_aws_scheduler_schedule_shutdown]
}
