locals {
  firelens_enabled = contains(keys(var.images), "log-router")
  log_groups = merge(
    { for k, v in aws_cloudwatch_log_group.main : k => v.name },
    { for k, v in aws_cloudwatch_log_group.job : k => v.name }
  )
  # The AWS for Fluent Bit ARM64 image is supplied by digest through the release flow.
  router_definitions = { for k, group in local.log_groups : k => [{
    name              = "log-router"
    image             = lookup(var.images, "log-router", "")
    user              = "1001"
    essential         = true
    memoryReservation = 64
    firelensConfiguration = {
      type    = "fluentbit"
      options = { "enable-ecs-log-metadata" = "true" }
    }
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = group
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "router"
      }
    }
  }] if local.firelens_enabled }
  app_log_configuration = { for k, group in local.log_groups : k => (
    local.firelens_enabled ? {
      logDriver = "awsfirelens"
      options = tomap({
        Name              = "cloudwatch_logs"
        region            = "ap-northeast-1"
        log_group_name    = group
        log_stream_prefix = "app-"
        auto_create_group = "false"
      })
      } : {
      logDriver = "awslogs"
      options = tomap({
        "awslogs-group"         = group
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "ecs"
      })
    }
  ) }
}
