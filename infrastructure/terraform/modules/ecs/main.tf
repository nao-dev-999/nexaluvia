resource "aws_ecs_cluster" "main" {
  name = var.local_name
  dynamic "configuration" {
    for_each = var.local_work_exec_enabled ? [1] : []
    content {
      execute_command_configuration {
        kms_key_id = var.data_key_arn
        logging    = "OVERRIDE"
        log_configuration {
          cloud_watch_encryption_enabled = true
          cloud_watch_log_group_name     = "/ec/${var.environment}/work/app"
        }
      }
    }
  }
  setting {
    name  = "containerInsights"
    value = "enabled"
  }
}

resource "terraform_data" "ready_aws_ecs_task_definition_main" {
  input = [var.ready_aws_cloudwatch_log_group_classified]
}

resource "aws_ecs_task_definition" "main" {
  for_each                 = var.local_services
  family                   = "${var.local_name}-${each.key}"
  skip_destroy             = true # Keep previous task definitions for rollback.
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = tostring(each.value.cpu)
  memory                   = tostring(each.value.memory)
  execution_role_arn       = var.execution_role_arns[each.key]
  task_role_arn            = var.task_role_arns[each.key]
  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = "ARM64"
  }
  depends_on = [terraform_data.ready_aws_ecs_task_definition_main]
  volume { name = "tmp" }
  container_definitions = jsonencode(concat([{
    name                   = each.key
    image                  = var.images[each.key]
    essential              = true
    stopTimeout            = each.key == "api" ? 120 : 30
    user                   = "1000"
    readonlyRootFilesystem = true
    portMappings           = [{ containerPort = each.value.port, protocol = "tcp" }]
    mountPoints            = [{ sourceVolume = "tmp", containerPath = "/tmp", readOnly = false }]
    environment = [for k, v in merge({
      NEXALUVIA_ENV             = var.environment
      NEXALUVIA_DATABASE_HOST   = var.endpoints.database
      NEXALUVIA_REDIS_HOST      = var.endpoints.cache
      NEXALUVIA_OPENSEARCH_HOST = var.endpoints.search
      }, each.key == "api" ? {
      DB_WRITER_URL                    = var.endpoints.database
      DB_READER_URL                    = try(var.endpoints.database_reader, "")
      DB_SECRET_ID                     = lookup(var.runtime_db_secret_arns, "api", "")
      CHECKOUT_STANDARD_FEE            = tostring(var.checkout.standard_fee)
      CHECKOUT_REMOTE_FEE              = tostring(var.checkout.remote_fee)
      CHECKOUT_FREE_THRESHOLD          = tostring(var.checkout.free_threshold)
      CHECKOUT_TAX_RATE                = tostring(var.checkout.tax_rate)
      CHECKOUT_OKINAWA_POSTAL_PREFIXES = join(",", var.checkout.okinawa_postal_prefixes)
      CHECKOUT_REMOTE_POSTAL_PREFIXES  = join(",", var.checkout.remote_postal_prefixes)
      } : {}, var.local_screen_maintenance_enabled && contains(["api", "www"], each.key) ? {
      NEXALUVIA_SCREEN_MAINTENANCE_ENABLED = "true"
      } : {}, var.local_screen_maintenance_enabled && each.key == "api" ? {
      SPRING_DATA_REDIS_HOST        = var.endpoints.cache
      SPRING_DATA_REDIS_SSL_ENABLED = "true"
    } : {}) : { name = k, value = v }]
    secrets          = [for k, v in lookup(var.secret_arns, each.key, {}) : { name = k, valueFrom = v }]
    logConfiguration = var.local_app_log_configuration[each.key]
  }], try(var.local_router_definitions[each.key], [])))
  lifecycle {
    precondition {
      condition = each.key != "api" || (
        try(trimspace(var.endpoints.database) != "", false) &&
        try(trimspace(var.endpoints.database_reader) != "", false) &&
        can(regex("^arn:aws:secretsmanager:", var.runtime_db_secret_arns["api"]))
      )
      error_message = "API database requires the dedicated runtime DB secret and both writer and reader endpoints."
    }
    precondition {
      condition     = !var.local_screen_maintenance_enabled || (each.key != "api" || alltrue([for key in ["SPRING_DATA_REDIS_USERNAME", "SPRING_DATA_REDIS_PASSWORD"] : contains(keys(lookup(var.secret_arns, "api", {})), key)])) && (each.key != "www" || contains(keys(lookup(var.secret_arns, "www", {})), "ADMISSION_REDIS_URL"))
      error_message = "Screen maintenance requires API Redis credentials and the shop's Redis URL secret."
    }
  }
}

resource "terraform_data" "ready_aws_ecs_service_main" {
  input = [var.ready_aws_lb_listener_rule_www, var.ready_aws_lb_listener_rule_admin, var.ready_aws_lb_listener_rule_api, var.ready_aws_lb_listener_rule_webhook, var.ready_aws_iam_role_policy_attachment_deploy]
}

resource "aws_ecs_service" "main" {
  for_each               = var.local_services
  name                   = each.key
  cluster                = aws_ecs_cluster.main.id
  task_definition        = aws_ecs_task_definition.main[each.key].arn
  desired_count          = var.config.task_count
  launch_type            = "FARGATE"
  platform_version       = "1.4.0"
  enable_execute_command = false
  dynamic "deployment_circuit_breaker" {
    for_each = var.environment == "dev" || each.key == "admin" ? [1] : []
    content {
      enable   = true
      rollback = true
    }
  }
  deployment_configuration {
    strategy             = var.environment != "dev" && each.key != "admin" ? "CANARY" : "ROLLING"
    bake_time_in_minutes = var.environment != "dev" && each.key != "admin" ? 30 : null
    dynamic "canary_configuration" {
      for_each = var.environment != "dev" && each.key != "admin" ? [1] : []
      content {
        canary_percent              = 10
        canary_bake_time_in_minutes = 10
      }
    }
  }
  dynamic "alarms" {
    for_each = var.environment != "dev" ? [1] : []
    content {
      alarm_names = concat([var.aws_cloudwatch_metric_alarm_deploy_5xx[each.key].alarm_name], each.key == "admin" ? [] : [var.aws_cloudwatch_metric_alarm_deploy_slow[each.key].alarm_name])
      enable      = true
      rollback    = true
    }
  }
  network_configuration {
    subnets          = var.network.subnets.app
    security_groups  = [var.network.sg_ids[each.key]]
    assign_public_ip = false
  }
  load_balancer {
    target_group_arn = var.aws_lb_target_group_main[each.key].arn
    container_name   = each.key
    container_port   = each.value.port
    dynamic "advanced_configuration" {
      for_each = var.environment != "dev" && each.key != "admin" ? [1] : []
      content {
        alternate_target_group_arn = var.aws_lb_target_group_alternate[each.key].arn
        production_listener_rule   = each.key == "www" ? var.aws_lb_listener_rule_www.arn : var.aws_lb_listener_rule_api.arn
        role_arn                   = var.aws_iam_role_deploy[0].arn
      }
    }
  }
  dynamic "load_balancer" {
    for_each = each.key == "api" ? [1] : []
    content {
      target_group_arn = var.aws_lb_target_group_main["webhook"].arn
      container_name   = "api"
      container_port   = each.value.port
      dynamic "advanced_configuration" {
        for_each = var.environment != "dev" ? [1] : []
        content {
          alternate_target_group_arn = var.aws_lb_target_group_alternate["webhook"].arn
          production_listener_rule   = var.aws_lb_listener_rule_webhook.arn
          role_arn                   = var.aws_iam_role_deploy[0].arn
        }
      }
    }
  }
  health_check_grace_period_seconds = 60
  depends_on                        = [terraform_data.ready_aws_ecs_service_main]
  lifecycle {
    ignore_changes = [desired_count]
    precondition {
      condition     = length(var.office_cidrs) > 0
      error_message = "An approved office CIDR is required for the admin listener."
    }
  }
}

resource "aws_appautoscaling_target" "main" {
  for_each           = { for k, v in var.local_services : k => v if var.config.www_max > 2 && k != "admin" }
  min_capacity       = var.config.task_count
  max_capacity       = each.key == "api" ? var.config.api_max : var.config.www_max
  resource_id        = "service/${aws_ecs_cluster.main.name}/${aws_ecs_service.main[each.key].name}"
  scalable_dimension = "ecs:service:DesiredCount"
  service_namespace  = "ecs"
}

resource "aws_appautoscaling_policy" "cpu" {
  for_each           = aws_appautoscaling_target.main
  name               = "${var.local_name}-${each.key}-cpu"
  policy_type        = "TargetTrackingScaling"
  resource_id        = each.value.resource_id
  scalable_dimension = each.value.scalable_dimension
  service_namespace  = each.value.service_namespace
  target_tracking_scaling_policy_configuration {
    target_value       = 60
    scale_out_cooldown = 60
    scale_in_cooldown  = 300
    predefined_metric_specification { predefined_metric_type = "ECSServiceAverageCPUUtilization" }
  }
}

resource "terraform_data" "ready_aws_ecs_task_definition_job" {
  input = [var.ready_aws_cloudwatch_log_group_classified]
}

resource "aws_ecs_task_definition" "job" {
  for_each                 = var.local_jobs
  family                   = "${var.local_name}-${each.key}"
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
  depends_on = [terraform_data.ready_aws_ecs_task_definition_job]
  volume { name = "tmp" }
  container_definitions = jsonencode(concat([{
    name                   = each.key
    image                  = each.value
    user                   = "1000"
    essential              = true
    readonlyRootFilesystem = !(each.key == "work" && var.local_work_exec_enabled)
    linuxParameters        = each.key == "work" && var.local_work_exec_enabled ? { initProcessEnabled = true } : null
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
    logConfiguration = var.local_app_log_configuration[each.key]
  }], try(var.local_router_definitions[each.key], [])))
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
