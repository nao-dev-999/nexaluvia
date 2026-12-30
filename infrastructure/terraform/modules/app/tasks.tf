locals {
  # Task images are optional until the build/release workflow supplies digest-pinned images.
  jobs = { for k in ["batch", "migration", "work"] : k => var.images[k] if contains(keys(var.images), k) }
}
resource "aws_cloudwatch_log_group" "job" {
  for_each          = local.jobs
  name              = "/ecs/${local.name}/${each.key}"
  retention_in_days = 90
}
resource "aws_ecs_task_definition" "job" {
  for_each                 = local.jobs
  family                   = "${local.name}-${each.key}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = tostring(var.config.api_cpu)
  memory                   = tostring(var.config.api_cpu * 2)
  execution_role_arn       = var.execution_role_arns[each.key]
  task_role_arn            = var.task_role_arns[each.key]
  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = "ARM64"
  }
  volume { name = "tmp" }
  container_definitions = jsonencode([{
    name                   = each.key
    image                  = each.value
    user                   = "1000"
    essential              = true
    readonlyRootFilesystem = true
    stopTimeout            = 120
    mountPoints            = [{ sourceVolume = "tmp", containerPath = "/tmp", readOnly = false }]
    environment = [
      { name = "NEXALUVIA_ENV", value = var.environment },
      { name = "NEXALUVIA_DATABASE_HOST", value = var.endpoints.database },
      { name = "NEXALUVIA_OPENSEARCH_HOST", value = var.endpoints.search },
      { name = "TZ", value = "UTC" }
    ]
    secrets = [for k, v in lookup(var.secret_arns, each.key, {}) : { name = k, valueFrom = v }]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = aws_cloudwatch_log_group.job[each.key].name
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "ecs"
      }
    }
  }])
  lifecycle {
    precondition {
      condition     = can(regex("@sha256:[a-f0-9]{64}$", each.value))
      error_message = "Job image must be pinned by SHA-256 digest."
    }
  }
}
output "job_task_definition_arns" { value = { for k, v in aws_ecs_task_definition.job : k => v.arn } }
