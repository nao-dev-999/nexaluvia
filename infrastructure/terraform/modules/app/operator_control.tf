variable "enable_operator_control" {
  type    = bool
  default = false
}
locals {
  operator_name = "${local.name}-operator-control"
}
data "archive_file" "operator_control" {
  count       = var.enable_operator_control ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/operator_control.py"
  output_path = "${path.root}/.terraform/operator_control.zip"
}
resource "aws_cloudwatch_log_group" "operator_control" {
  count             = var.enable_operator_control ? 1 : 0
  name              = "/aws/lambda/${local.operator_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_iam_role" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  name  = local.operator_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "operator_control" {
  count = var.enable_operator_control ? 1 : 0
  role  = aws_iam_role.operator_control[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat([
      { Effect = "Allow", Action = "ecs:UpdateService", Resource = [for v in aws_ecs_service.main : v.id] },
      { Effect = "Allow", Action = ["elasticloadbalancing:ModifyRule"], Resource = [for v in aws_lb_listener_rule.maintenance : v.arn] },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.operator_control[0].arn}:*" }
      ], [for statement in [
        { Effect = "Allow", Action = ["scheduler:GetSchedule", "scheduler:UpdateSchedule"], Resource = [for v in aws_scheduler_schedule.job : v.arn] },
        { Effect = "Allow", Action = "iam:PassRole", Resource = try(aws_iam_role.job_scheduler[0].arn, ""), Condition = { StringEquals = { "iam:PassedToService" = "scheduler.amazonaws.com" } } }
        ] : statement if length(local.job_schedules) > 0], [for statement in [
        { Effect = "Allow", Action = "states:StartExecution", Resource = try(aws_sfn_state_machine.jobnet["90"].arn, "") }
    ] : statement if contains(local.job_workflows, "90")])
  })
}
resource "aws_lambda_function" "operator_control" {
  count                          = var.enable_operator_control ? 1 : 0
  function_name                  = local.operator_name
  role                           = aws_iam_role.operator_control[0].arn
  runtime                        = "python3.13"
  architectures                  = ["arm64"]
  handler                        = "operator_control.handler"
  filename                       = data.archive_file.operator_control[0].output_path
  source_code_hash               = data.archive_file.operator_control[0].output_base64sha256
  timeout                        = 30
  reserved_concurrent_executions = 1
  environment {
    variables = {
      CONFIG = jsonencode({
        cluster        = aws_ecs_cluster.main.arn
        services       = { for k in keys(local.services) : k => [var.config.task_count, k == "api" ? var.config.api_max : var.config.www_max] }
        schedules      = { for k, v in aws_scheduler_schedule.job : k => { name = v.name, arn = aws_sfn_state_machine.jobnet[k].arn } }
        schedule_group = try(aws_scheduler_schedule_group.job[0].name, null)
        schedule_role  = try(aws_iam_role.job_scheduler[0].arn, null)
        manual         = try(aws_sfn_state_machine.jobnet["90"].arn, null)
        maintenance    = { for k, v in aws_lb_listener_rule.maintenance : k => { arn = v.arn, host = var.hosts[k] } }
      })
    }
  }
  depends_on = [aws_iam_role_policy.operator_control]
}
output "operator_control_arn" { value = try(aws_lambda_function.operator_control[0].arn, null) }

# Reserved rules are dormant until toggled by the constrained operator Lambda.
# Webhook priority 5 is intentionally kept above the public maintenance rule.
resource "aws_lb_listener_rule" "maintenance" {
  for_each     = var.enable_operator_control ? { www = "443", api = "8443" } : {}
  listener_arn = aws_lb_listener.main[each.value].arn
  priority     = 6
  action {
    type = "fixed-response"
    fixed_response {
      content_type = each.key == "api" ? "application/json" : "text/html"
      message_body = each.key == "api" ? "{\"code\":\"E0008\" }" : "<!doctype html><html lang=\"ja\"><meta charset=\"utf-8\"><title>メンテナンス中</title><h1>メンテナンス中</h1><p>しばらくしてからアクセスしてください。</p></html>"
      status_code  = "503"
    }
  }
  condition {
    host_header { values = ["maintenance-disabled.invalid"] }
  }
  lifecycle { ignore_changes = [condition] }
}
