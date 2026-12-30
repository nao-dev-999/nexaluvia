locals {
  # Task images are optional until the build/release workflow supplies digest-pinned images.
  jobs = { for k in ["batch", "migration", "work"] : k => var.images[k] if contains(keys(var.images), k) }
}
resource "aws_cloudwatch_log_group" "job" {
  for_each          = local.jobs
  name              = "/ecs/${local.name}/${each.key}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_ecs_task_definition" "job" {
  for_each                 = local.jobs
  family                   = "${local.name}-${each.key}"
  skip_destroy             = true # Running jobnets may launch another task on the old revision.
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
  depends_on = [aws_cloudwatch_log_group.classified]
  volume { name = "tmp" }
  container_definitions = jsonencode(concat([{
    name                   = each.key
    image                  = each.value
    user                   = "1000"
    essential              = true
    readonlyRootFilesystem = !(each.key == "work" && local.work_exec_enabled)
    linuxParameters        = each.key == "work" && local.work_exec_enabled ? { initProcessEnabled = true } : null
    stopTimeout            = 120
    mountPoints            = [{ sourceVolume = "tmp", containerPath = "/tmp", readOnly = false }]
    environment = concat([
      { name = "NEXALUVIA_ENV", value = var.environment },
      { name = "NEXALUVIA_DATABASE_HOST", value = var.endpoints.database },
      { name = "NEXALUVIA_OPENSEARCH_HOST", value = var.endpoints.search },
      { name = "TZ", value = "UTC" },
      { name = "NEXALUVIA_LOGS_BUCKET", value = var.bucket_names["logs"] },
      { name = "NEXALUVIA_OPLOGS_BUCKET", value = var.bucket_names["oplogs"] }
    ], each.key == "batch" && contains(keys(var.runtime_db_secret_arns), "batch") ? [{ name = "NEXALUVIA_BATCH_DB_SECRET_ARN", value = var.runtime_db_secret_arns["batch"] }] : [])
    secrets          = [for k, v in lookup(var.secret_arns, each.key, {}) : { name = k, valueFrom = v } if each.key != "work"]
    logConfiguration = local.app_log_configuration[each.key]
  }], try(local.router_definitions[each.key], [])))
  lifecycle {
    precondition {
      condition     = each.key != "work" || length(lookup(var.secret_arns, "work", {})) == 0
      error_message = "Work tasks use individual operator database credentials, never injected shared secrets."
    }
    precondition {
      condition     = can(regex("@sha256:[a-f0-9]{64}$", each.value))
      error_message = "Job image must be pinned by SHA-256 digest."
    }
  }
}
output "job_task_definition_arns" { value = { for k, v in aws_ecs_task_definition.job : k => v.arn } }


variable "enable_work_exec" {
  type    = bool
  default = false
}
locals {
  work_exec_enabled = var.enable_work_exec && var.environment == "prod" && contains(keys(local.jobs), "work")
}
output "work_exec" {
  value = local.work_exec_enabled ? {
    cluster         = aws_ecs_cluster.main.arn
    task_definition = aws_ecs_task_definition.job["work"].arn
    subnets         = var.network.subnets.app
    security_group  = var.network.sg_ids.work
  } : null
}

variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
}

# Only non-secret deployment metadata; the app root owns task revisions and images.
output "release_context" {
  value = {
    images            = var.images
    cluster           = aws_ecs_cluster.main.name
    service_tasks     = { for name, task in aws_ecs_task_definition.main : name => task.arn }
    migration_task    = try(aws_ecs_task_definition.job["migration"].arn, null)
    migration_subnets = var.network.subnets.app
    migration_sg      = var.network.sg_ids.migration
    static_bucket     = var.bucket_names["static"]
  }
}
