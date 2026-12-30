variable "enable_operator_control" {
  type = bool
  default = false
}
locals {
  operator_name = "${local.name}-operator-control"
}
data "archive_file" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  type = "zip"
  source_file = "${path.module}/lambda/operator_control.py"
  output_path = "${path.root}/.terraform/operator_control.zip"
}
resource "aws_cloudwatch_log_group" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  name = "/aws/lambda/${local.operator_name}"
  retention_in_days = 14
  kms_key_id = var.data_key_arn
}
resource "aws_iam_role" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  name = local.operator_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{Effect = "Allow", Principal = {Service = "lambda.amazonaws.com"}, Action = "sts:AssumeRole"}]
  })
}
resource "aws_iam_role_policy" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  role = aws_iam_role.operator_control[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat([
      {Effect = "Allow", Action = "ecs:UpdateService", Resource = [for v in aws_ecs_service.main : v.id]},
      {Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.operator_control[0].arn}:*"}
    ], length(local.job_schedules) > 0 ? [
      {Effect = "Allow", Action = ["scheduler:GetSchedule", "scheduler:UpdateSchedule"], Resource = [for v in aws_scheduler_schedule.job : v.arn]},
      {Effect = "Allow", Action = "iam:PassRole", Resource = aws_iam_role.job_scheduler[0].arn, Condition = {StringEquals = {"iam:PassedToService" = "scheduler.amazonaws.com"}}}
    ] : [], contains(local.job_workflows, "90") ? [
      {Effect = "Allow", Action = "states:StartExecution", Resource = aws_sfn_state_machine.jobnet["90"].arn}
    ] : [])
  })
}
resource "aws_lambda_function" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  function_name = local.operator_name
  role = aws_iam_role.operator_control[0].arn
  runtime = "python3.13"
  architectures = ["arm64"]
  handler = "operator_control.handler"
  filename = data.archive_file.operator_control[0].output_path
  source_code_hash = data.archive_file.operator_control[0].output_base64sha256
  timeout = 30
  reserved_concurrent_executions = 1
  environment {
    variables = {
      CONFIG = jsonencode({
        cluster = aws_ecs_cluster.main.arn
        services = {for k in keys(local.services) : k => [var.config.task_count, k == "api" ? var.config.api_max : var.config.www_max]}
        schedules = {for k, v in aws_scheduler_schedule.job : k => {name = v.name, group = v.group_name, arn = aws_sfn_state_machine.jobnet[k].arn, role = aws_iam_role.job_scheduler[0].arn}}
        manual = try(aws_sfn_state_machine.jobnet["90"].arn, null)
      })
    }
  }
  depends_on = [aws_iam_role_policy.operator_control]
}
output "operator_control_arn" { value = try(aws_lambda_function.operator_control[0].arn, null) }
