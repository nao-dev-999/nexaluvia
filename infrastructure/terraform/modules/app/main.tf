variable "environment" { type = string }
variable "config" { type = any }
variable "network" { type = any }
variable "endpoints" { type = any }
variable "hosts" {
  type = map(string)
  validation {
    condition     = toset(keys(var.hosts)) == toset(["www", "admin", "api"]) && length(distinct(values(var.hosts))) == 3 && alltrue([for h in values(var.hosts) : can(regex("^[A-Za-z0-9.-]+[.][A-Za-z]{2,}$", h)) && !endswith(h, ".test") && !endswith(h, ".example")])
    error_message = "Provide three distinct owned DNS names for www, admin, api; test placeholders cannot be deployed."
  }
}
variable "office_cidrs" { type = set(string) }
variable "images" {
  type = map(string)
  validation {
    condition     = alltrue([for k in ["www", "admin", "api"] : can(regex("@sha256:[a-f0-9]{64}$", var.images[k]))]) && alltrue([for image in values(var.images) : can(regex("@sha256:[a-f0-9]{64}$", image))])
    error_message = "Each application image must be pinned by its SHA-256 digest."
  }
}
variable "execution_role_arns" { type = map(string) }
variable "task_role_arns" { type = map(string) }
variable "secret_arns" {
  type    = map(map(string))
  default = {}
}
locals {
  name = "ec-${var.environment}"
  services = {
    www   = { port = 3000, cpu = var.config.www_cpu, memory = var.config.www_cpu * 2, health = "/health" }
    admin = { port = 3000, cpu = var.config.www_cpu, memory = var.config.www_cpu * 2, health = "/health" }
    api   = { port = 8080, cpu = var.config.api_cpu, memory = var.config.api_cpu * 2, health = "/health" }
  }
}
resource "aws_lb" "main" {
  name                       = local.name
  internal                   = true
  load_balancer_type         = "application"
  security_groups            = [var.network.sg_ids.alb]
  subnets                    = var.network.subnets.entry
  drop_invalid_header_fields = true
  enable_deletion_protection = var.config.deletion_protection
  access_logs {
    bucket  = var.bucket_names["alb-logs"]
    enabled = true
  }
}
resource "aws_lb_target_group" "main" {
  for_each             = merge(local.services, { webhook = local.services.api })
  name                 = "${local.name}-${each.key}"
  port                 = each.value.port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = var.network.vpc_id
  deregistration_delay = 30
  health_check {
    interval            = 10
    healthy_threshold   = 2
    unhealthy_threshold = 3
    path                = each.value.health
    matcher             = "200"
  }
}
resource "aws_lb_listener" "main" {
  for_each          = toset(["443", "8443"])
  load_balancer_arn = aws_lb.main.arn
  port              = tonumber(each.key)
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = aws_acm_certificate_validation.alb.certificate_arn
  default_action {
    type = "fixed-response"
    fixed_response {
      content_type = "text/plain"
      message_body = "Not Found"
      status_code  = "404"
    }
  }
}
resource "aws_lb_listener_rule" "www" {
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 10
  action {
    type = "forward"
    forward {
      target_group {
        arn    = aws_lb_target_group.main["www"].arn
        weight = 100
      }
      dynamic "target_group" {
        for_each = var.environment == "dev" ? [] : [1]
        content {
          arn    = aws_lb_target_group.alternate["www"].arn
          weight = 0
        }
      }
    }
  }
  condition {
    host_header { values = [var.hosts["www"]] }
  }
  condition {
    source_ip { values = var.network.entry_cidrs }
  }
  lifecycle { ignore_changes = [action] }
}
resource "aws_lb_listener_rule" "admin" {
  count        = length(var.office_cidrs) > 0 ? 1 : 0
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 20
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.main["admin"].arn
  }
  condition {
    host_header { values = [var.hosts["admin"]] }
  }
  condition {
    source_ip { values = sort(tolist(var.office_cidrs)) }
  }
}
resource "aws_lb_listener_rule" "api" {
  listener_arn = aws_lb_listener.main["8443"].arn
  priority     = 10
  action {
    type = "forward"
    forward {
      target_group {
        arn    = aws_lb_target_group.main["api"].arn
        weight = 100
      }
      dynamic "target_group" {
        for_each = var.environment == "dev" ? [] : [1]
        content {
          arn    = aws_lb_target_group.alternate["api"].arn
          weight = 0
        }
      }
    }
  }
  condition {
    host_header { values = [var.hosts["api"]] }
  }
  lifecycle { ignore_changes = [action] }
}
resource "aws_ecs_cluster" "main" {
  name = local.name
  dynamic "configuration" {
    for_each = local.work_exec_enabled ? [1] : []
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
resource "aws_cloudwatch_log_group" "main" {
  for_each          = local.services
  name              = "/ecs/${local.name}/${each.key}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
resource "aws_ecs_task_definition" "main" {
  for_each                 = local.services
  family                   = "${local.name}-${each.key}"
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
  depends_on = [aws_cloudwatch_log_group.classified]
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
      }, each.key == "api" && var.enable_api_database ? {
      SPRING_PROFILES_INCLUDE = "database"
      DB_WRITER_URL           = var.endpoints.database
      DB_READER_URL           = try(var.endpoints.database_reader, "")
      DB_SECRET_ID            = lookup(var.runtime_db_secret_arns, "api", "")
      DB_WRITER_POOL_SIZE     = "10"
      DB_READER_POOL_SIZE     = "5"
      } : {}, local.screen_maintenance_enabled && contains(["api", "www"], each.key) ? {
      NEXALUVIA_SCREEN_MAINTENANCE_ENABLED = "true"
      } : {}, local.screen_maintenance_enabled && each.key == "api" ? {
      SPRING_DATA_REDIS_HOST            = var.endpoints.cache
      SPRING_DATA_REDIS_PORT            = "6379"
      SPRING_DATA_REDIS_SSL_ENABLED     = "true"
      SPRING_DATA_REDIS_TIMEOUT         = "1s"
      SPRING_DATA_REDIS_CONNECT_TIMEOUT = "1s"
    } : {}) : { name = k, value = v }]
    secrets          = [for k, v in lookup(var.secret_arns, each.key, {}) : { name = k, valueFrom = v }]
    logConfiguration = local.app_log_configuration[each.key]
  }], try(local.router_definitions[each.key], [])))
  lifecycle {
    precondition {
      condition     = each.key != "api" || !var.enable_api_database || (contains(keys(var.runtime_db_secret_arns), "api") && try(var.endpoints.database_reader != "", false))
      error_message = "API database requires the dedicated runtime DB secret and reader endpoint."
    }
    precondition {
      condition     = !local.screen_maintenance_enabled || (each.key != "api" || alltrue([for key in ["SPRING_DATA_REDIS_USERNAME", "SPRING_DATA_REDIS_PASSWORD"] : contains(keys(lookup(var.secret_arns, "api", {})), key)])) && (each.key != "www" || contains(keys(lookup(var.secret_arns, "www", {})), "ADMISSION_REDIS_URL"))
      error_message = "Screen maintenance requires API Redis credentials and the shop's Redis URL secret."
    }
  }
}
resource "aws_ecs_service" "main" {
  for_each               = local.services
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
      alarm_names = concat([aws_cloudwatch_metric_alarm.deploy_5xx[each.key].alarm_name], each.key == "admin" ? [] : [aws_cloudwatch_metric_alarm.deploy_slow[each.key].alarm_name])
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
    target_group_arn = aws_lb_target_group.main[each.key].arn
    container_name   = each.key
    container_port   = each.value.port
    dynamic "advanced_configuration" {
      for_each = var.environment != "dev" && each.key != "admin" ? [1] : []
      content {
        alternate_target_group_arn = aws_lb_target_group.alternate[each.key].arn
        production_listener_rule   = each.key == "www" ? aws_lb_listener_rule.www.arn : aws_lb_listener_rule.api.arn
        role_arn                   = aws_iam_role.deploy[0].arn
      }
    }
  }
  dynamic "load_balancer" {
    for_each = each.key == "api" ? [1] : []
    content {
      target_group_arn = aws_lb_target_group.main["webhook"].arn
      container_name   = "api"
      container_port   = each.value.port
      dynamic "advanced_configuration" {
        for_each = var.environment != "dev" ? [1] : []
        content {
          alternate_target_group_arn = aws_lb_target_group.alternate["webhook"].arn
          production_listener_rule   = aws_lb_listener_rule.webhook.arn
          role_arn                   = aws_iam_role.deploy[0].arn
        }
      }
    }
  }
  health_check_grace_period_seconds = 60
  depends_on                        = [aws_lb_listener_rule.www, aws_lb_listener_rule.admin, aws_lb_listener_rule.api, aws_lb_listener_rule.webhook, aws_iam_role_policy_attachment.deploy]
  lifecycle {
    ignore_changes = [desired_count]
    precondition {
      condition     = length(var.office_cidrs) > 0
      error_message = "An approved office CIDR is required for the admin listener."
    }
  }
}
resource "aws_appautoscaling_target" "main" {
  for_each           = { for k, v in local.services : k => v if var.config.www_max > 2 && k != "admin" }
  min_capacity       = var.config.task_count
  max_capacity       = each.key == "api" ? var.config.api_max : var.config.www_max
  resource_id        = "service/${aws_ecs_cluster.main.name}/${aws_ecs_service.main[each.key].name}"
  scalable_dimension = "ecs:service:DesiredCount"
  service_namespace  = "ecs"
}
resource "aws_appautoscaling_policy" "cpu" {
  for_each           = aws_appautoscaling_target.main
  name               = "${local.name}-${each.key}-cpu"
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
output "alb_arn" { value = aws_lb.main.arn }
output "alb_dns_name" { value = aws_lb.main.dns_name }
output "cluster_name" { value = aws_ecs_cluster.main.name }

resource "aws_lb_listener_rule" "webhook" {
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 5
  action {
    type = "forward"
    forward {
      target_group {
        arn    = aws_lb_target_group.main["webhook"].arn
        weight = 100
      }
      dynamic "target_group" {
        for_each = var.environment == "dev" ? [] : [1]
        content {
          arn    = aws_lb_target_group.alternate["webhook"].arn
          weight = 0
        }
      }
    }
  }
  condition {
    host_header { values = [var.hosts["www"]] }
  }
  condition {
    source_ip { values = var.network.entry_cidrs }
  }
  condition {
    path_pattern { values = ["/v1/webhooks/*"] }
  }
  condition {
    http_request_method { values = ["POST"] }
  }
  lifecycle { ignore_changes = [action] }
}

resource "aws_lb_listener_rule" "admin_canary" {
  count        = contains(keys(local.canaries), "admin-login") ? 1 : 0
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 21
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.main["admin"].arn
  }
  condition {
    host_header { values = [var.hosts["admin"]] }
  }
  condition {
    source_ip { values = var.network.app_cidrs }
  }
  condition {
    path_pattern { values = ["/login"] }
  }
}

variable "enable_api_database" {
  type    = bool
  default = false
}
