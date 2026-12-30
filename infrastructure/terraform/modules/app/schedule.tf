variable "enable_shutdown_schedule" {
  type    = bool
  default = false
}
variable "database_cluster_identifier" { type = string }
locals {
  scheduled = var.config.shutdown
  schedules = merge(
    { for key, svc in local.services : "${key}-start" => { cron = "cron(15 8 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:ecs:updateService", input = jsonencode({ Cluster = aws_ecs_cluster.main.name, Service = key, DesiredCount = var.config.task_count }) } },
    { for key, svc in local.services : "${key}-stop" => { cron = "cron(0 22 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:ecs:updateService", input = jsonencode({ Cluster = aws_ecs_cluster.main.name, Service = key, DesiredCount = 0 }) } },
    {
      db-start = { cron = "cron(0 8 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:rds:startDBCluster", input = jsonencode({ DbClusterIdentifier = var.database_cluster_identifier }) }
      db-stop  = { cron = "cron(15 22 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:rds:stopDBCluster", input = jsonencode({ DbClusterIdentifier = var.database_cluster_identifier }) }
    }
  )
}
resource "aws_scheduler_schedule_group" "shutdown" {
  count = local.scheduled ? 1 : 0
  name  = "${local.name}-shutdown"
}
resource "aws_iam_role" "scheduler" {
  count = local.scheduled ? 1 : 0
  name  = "${local.name}-shutdown"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Service = "scheduler.amazonaws.com" }, Action = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = aws_scheduler_schedule_group.shutdown[0].arn } }
    }]
  })
}
resource "aws_iam_role_policy" "scheduler" {
  count = local.scheduled ? 1 : 0
  role  = aws_iam_role.scheduler[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:UpdateService"], Resource = [for svc in aws_ecs_service.main : svc.id] },
      { Effect = "Allow", Action = ["rds:StartDBCluster", "rds:StopDBCluster"], Resource = "arn:aws:rds:ap-northeast-1:${var.account_id}:cluster:${var.database_cluster_identifier}" }
    ]
  })
}
resource "aws_scheduler_schedule" "shutdown" {
  for_each                     = local.scheduled ? local.schedules : {}
  name                         = "${local.name}-${each.key}"
  group_name                   = aws_scheduler_schedule_group.shutdown[0].name
  state                        = var.enable_shutdown_schedule ? "ENABLED" : "DISABLED"
  schedule_expression          = each.value.cron
  schedule_expression_timezone = "Asia/Tokyo"
  flexible_time_window { mode = "OFF" }
  target {
    arn      = each.value.arn
    role_arn = aws_iam_role.scheduler[0].arn
    input    = each.value.input
    retry_policy {
      maximum_retry_attempts       = 1
      maximum_event_age_in_seconds = 300
    }
  }
  depends_on = [aws_iam_role_policy.scheduler]
}
