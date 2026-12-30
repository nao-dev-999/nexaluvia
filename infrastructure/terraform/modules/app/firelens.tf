locals {
  log_types        = { www = ["access", "app"], admin = ["access", "app"], api = ["access", "app", "external", "db"], batch = ["app", "external", "db"], migration = ["app"], work = ["app"] }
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
    environment       = [{ name = "NEXALUVIA_LOG_TYPES", value = "^(${join("|", local.log_types[k])})$" }]
    firelensConfiguration = {
      type = "fluentbit"
      options = {
        "enable-ecs-log-metadata" = "true"
        "config-file-type"        = "file"
        "config-file-value"       = "/fluent-bit/etc/nexaluvia.conf"
      }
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
        Name                    = "cloudwatch_logs"
        region                  = "ap-northeast-1"
        log_group_name          = "/ec/${var.environment}/${k}/app"
        log_group_template      = "/ec/${var.environment}/${k}/$logType"
        log-driver-buffer-limit = "4096"
        log_stream_prefix       = "app-"
        auto_create_group       = "false"
      })
      } : {
      logDriver = "awslogs"
      options = tomap({
        "awslogs-group"         = "/ec/${var.environment}/${k}/app"
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "ecs"
      })
    }
  ) }
}

resource "aws_cloudwatch_log_group" "classified" {
  for_each          = { for entry in flatten([for k, types in local.log_types : [for t in types : { service = k, type = t }]]) : "${entry.service}/${entry.type}" => entry if contains(keys(local.log_groups), entry.service) }
  name              = "/ec/${var.environment}/${each.key}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}
variable "data_key_arn" { type = string }
