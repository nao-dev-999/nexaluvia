variable "environment" { type = string }
variable "config" { type = any }
variable "network" { type = any }
variable "endpoints" { type = any }
variable "certificate_arn" { type = string }
variable "hosts" { type = map(string) }
variable "office_cidrs" { type = set(string) }
variable "images" {
  type = map(string)
  validation {
    condition     = alltrue([for k in ["www", "admin", "api"] : can(regex("@sha256:[a-f0-9]{64}$", var.images[k]))])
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
  name     = "ec-${var.environment}"
  services = {
    www   = { port = 3000, cpu = var.config.www_cpu, memory = var.config.www_cpu * 2, health = "/health" }
    admin = { port = 3000, cpu = var.config.www_cpu, memory = var.config.www_cpu * 2, health = "/health" }
    api   = { port = 8080, cpu = var.config.api_cpu, memory = var.config.api_cpu * 2, health = "/actuator/health" }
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
}
resource "aws_lb_target_group" "main" {
  for_each    = local.services
  name        = "${local.name}-${each.key}"
  port        = each.value.port
  protocol    = "HTTP"
  target_type = "ip"
  vpc_id      = var.network.vpc_id
  health_check {
    path    = each.value.health
    matcher = "200"
  }
}
resource "aws_lb_listener" "main" {
  for_each          = toset(["443", "8443"])
  load_balancer_arn = aws_lb.main.arn
  port              = tonumber(each.key)
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = var.certificate_arn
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
    type             = "forward"
    target_group_arn = aws_lb_target_group.main["www"].arn
  }
  condition {
    host_header { values = [var.hosts["www"]] }
  }
  condition {
    source_ip { values = var.network.entry_cidrs }
  }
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
    type             = "forward"
    target_group_arn = aws_lb_target_group.main["api"].arn
  }
  condition {
    host_header { values = [var.hosts["api"]] }
  }
}
resource "aws_ecs_cluster" "main" {
  name = local.name
  setting {
    name  = "containerInsights"
    value = "enabled"
  }
}
resource "aws_cloudwatch_log_group" "main" {
  for_each          = local.services
  name              = "/ecs/${local.name}/${each.key}"
  retention_in_days = 90
}
resource "aws_ecs_task_definition" "main" {
  for_each                 = local.services
  family                   = "${local.name}-${each.key}"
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
  volume { name = "tmp" }
  container_definitions = jsonencode([{
    name                   = each.key
    image                  = var.images[each.key]
    essential              = true
    user                   = "1000"
    readonlyRootFilesystem = true
    portMappings           = [{ containerPort = each.value.port, protocol = "tcp" }]
    mountPoints            = [{ sourceVolume = "tmp", containerPath = "/tmp", readOnly = false }]
    environment            = [for k, v in {
      NEXALUVIA_ENV             = var.environment
      NEXALUVIA_DATABASE_HOST   = var.endpoints.database
      NEXALUVIA_REDIS_HOST      = var.endpoints.cache
      NEXALUVIA_OPENSEARCH_HOST = var.endpoints.search
    } : { name = k, value = v }]
    secrets          = [for k, v in lookup(var.secret_arns, each.key, {}) : { name = k, valueFrom = v }]
    logConfiguration = {
      logDriver = "awslogs"
      options   = {
        "awslogs-group"         = aws_cloudwatch_log_group.main[each.key].name
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "ecs"
      }
    }
  }])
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
  deployment_circuit_breaker {
    enable   = true
    rollback = true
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
  }
  health_check_grace_period_seconds = 60
  depends_on                        = [aws_lb_listener_rule.www, aws_lb_listener_rule.admin, aws_lb_listener_rule.api]
  lifecycle {
    precondition {
      condition     = length(var.office_cidrs) > 0
      error_message = "An approved office CIDR is required for the admin listener."
    }
  }
}
resource "aws_appautoscaling_target" "main" {
  for_each           = { for k, v in local.services : k => v if var.config.www_max > 2 }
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
    target_value = 60
    predefined_metric_specification { predefined_metric_type = "ECSServiceAverageCPUUtilization" }
  }
}
output "alb_arn" { value = aws_lb.main.arn }
output "alb_dns_name" { value = aws_lb.main.dns_name }
output "cluster_name" { value = aws_ecs_cluster.main.name }
