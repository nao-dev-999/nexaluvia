variable "enable_job_watch" {
  type    = bool
  default = false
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
locals {
  job_watch_enabled = var.enable_job_watch && var.enable_job_schedules && length(local.job_schedules) > 0
  job_watch_name    = "${var.environment}-job-watch"
  job_namespace     = "Nexaluvia/${title(var.environment)}"
}
data "archive_file" "job_watch" {
  count       = local.job_watch_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/job_watch.py"
  output_path = "${path.root}/.terraform/job_watch.zip"
}
resource "aws_dynamodb_table" "job_watch" {
  count        = local.job_watch_enabled ? 1 : 0
  name         = local.job_watch_name
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "id"
  attribute {
    name = "id"
    type = "S"
  }
  ttl {
    attribute_name = "expires"
    enabled        = true
  }
  server_side_encryption { enabled = true }
}
resource "aws_cloudwatch_log_group" "job_watch" {
  count             = local.job_watch_enabled ? 1 : 0
  name              = "/aws/lambda/${local.job_watch_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_iam_role" "job_watch" {
  count = local.job_watch_enabled ? 1 : 0
  name  = local.job_watch_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "job_watch" {
  count = local.job_watch_enabled ? 1 : 0
  role  = aws_iam_role.job_watch[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["states:ListExecutions"], Resource = [for k in keys(local.job_schedules) : aws_sfn_state_machine.jobnet[k].arn] },
      { Effect = "Allow", Action = "scheduler:GetSchedule", Resource = [for k, v in aws_scheduler_schedule.job : v.arn] },
      { Effect = "Allow", Action = ["dynamodb:PutItem", "dynamodb:DeleteItem"], Resource = aws_dynamodb_table.job_watch[0].arn },
      { Effect = "Allow", Action = "cloudwatch:PutMetricData", Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = local.job_namespace } } },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.job_watch[0].arn}:*" }
    ]
  })
}
resource "aws_lambda_function" "job_watch" {
  count                          = local.job_watch_enabled ? 1 : 0
  function_name                  = local.job_watch_name
  role                           = aws_iam_role.job_watch[0].arn
  runtime                        = "python3.13"
  architectures                  = ["arm64"]
  handler                        = "job_watch.handler"
  filename                       = data.archive_file.job_watch[0].output_path
  source_code_hash               = data.archive_file.job_watch[0].output_base64sha256
  timeout                        = 120
  reserved_concurrent_executions = 1
  environment {
    variables = {
      TABLE     = aws_dynamodb_table.job_watch[0].name
      NAMESPACE = local.job_namespace
      CONFIG = jsonencode({ for k, v in aws_scheduler_schedule.job : k => {
        arn      = aws_sfn_state_machine.jobnet[k].arn
        name     = v.name
        group    = v.group_name
        cron     = v.schedule_expression
        deadline = var.environment == "test" ? lookup(var.test_job_deadlines, k, null) : null
      } })
    }
  }
  lifecycle {
    precondition {
      condition     = var.environment != "test" || toset(keys(var.test_job_deadlines)) == toset(keys(local.job_schedules))
      error_message = "Test schedules need explicitly approved matching deadline definitions."
    }
  }
  depends_on = [aws_iam_role_policy.job_watch]
}
resource "aws_cloudwatch_event_rule" "job_watch" {
  count               = local.job_watch_enabled ? 1 : 0
  name                = local.job_watch_name
  schedule_expression = "rate(5 minutes)"
}
resource "aws_lambda_permission" "job_watch" {
  count         = local.job_watch_enabled ? 1 : 0
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.job_watch[0].function_name
  principal     = "events.amazonaws.com"
  source_arn    = aws_cloudwatch_event_rule.job_watch[0].arn
}
resource "aws_cloudwatch_event_target" "job_watch" {
  count      = local.job_watch_enabled ? 1 : 0
  rule       = aws_cloudwatch_event_rule.job_watch[0].name
  arn        = aws_lambda_function.job_watch[0].arn
  depends_on = [aws_lambda_permission.job_watch]
}
resource "aws_cloudwatch_metric_alarm" "job_watch" {
  for_each            = local.job_watch_enabled ? toset(["JobDeadlineWarningCount", "JobDeadlineExceededCount", "JobWatchHeartbeat"]) : toset([])
  alarm_name          = "${local.job_watch_name}-${each.key}"
  namespace           = local.job_namespace
  metric_name         = each.key
  statistic           = "Sum"
  period              = each.key == "JobWatchHeartbeat" ? 900 : 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = each.key == "JobWatchHeartbeat" ? "LessThanThreshold" : "GreaterThanOrEqualToThreshold"
  treat_missing_data  = each.key == "JobWatchHeartbeat" ? "breaching" : "notBreaching"
  alarm_actions       = [each.key == "JobWatchHeartbeat" ? local.high_topic_arn : aws_sns_topic.alert.arn]
}
