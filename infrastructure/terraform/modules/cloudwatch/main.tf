resource "aws_cloudwatch_log_group" "approval" {
  count             = var.local_approval_enabled ? 1 : 0
  name              = "/aws/lambda/${var.local_approval_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_metric_alarm" "target_unhealthy" {
  for_each            = var.local_availability_groups
  alarm_name          = "${var.local_name}-${each.key}-unhealthy-targets"
  namespace           = "AWS/ApplicationELB"
  metric_name         = "UnHealthyHostCount"
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 2
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { LoadBalancer = var.aws_lb_main.arn_suffix, TargetGroup = each.value }
  alarm_actions       = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_metric_alarm" "tasks_zero" {
  for_each            = var.local_active_services
  alarm_name          = "${var.local_name}-${each.key}-tasks-zero"
  namespace           = "ECS/ContainerInsights"
  metric_name         = "RunningTaskCount"
  statistic           = "Minimum"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 1
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  dimensions          = { ClusterName = var.aws_ecs_cluster_main.name, ServiceName = each.key }
  alarm_actions       = var.config.shutdown ? [] : [var.local_high_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "task_shortage" {
  for_each            = var.local_active_services
  alarm_name          = "${var.local_name}-${each.key}-task-shortage"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 0
  treat_missing_data  = "missing"
  alarm_actions       = var.config.shutdown ? [] : [var.aws_sns_topic_alert.arn]
  metric_query {
    id          = "shortage"
    expression  = "IF(desired>0 AND running<desired,desired-running,0)"
    return_data = true
  }
  dynamic "metric_query" {
    for_each = { desired = "DesiredTaskCount", running = "RunningTaskCount" }
    content {
      id = metric_query.key
      metric {
        namespace   = "ECS/ContainerInsights"
        metric_name = metric_query.value
        period      = 60
        stat        = metric_query.key == "desired" ? "Maximum" : "Minimum"
        dimensions  = { ClusterName = var.aws_ecs_cluster_main.name, ServiceName = each.key }
      }
    }
  }
}

resource "aws_cloudwatch_metric_alarm" "acm" {
  count               = var.environment == "dev" ? 0 : 1
  alarm_name          = "${var.local_name}-alb-acm-expiry"
  namespace           = "AWS/CertificateManager"
  metric_name         = "DaysToExpiry"
  statistic           = "Minimum"
  period              = 86400
  evaluation_periods  = 1
  threshold           = 30
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "missing"
  dimensions          = { CertificateArn = var.aws_acm_certificate_alb.arn }
  alarm_actions       = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_metric_alarm" "edge_acm" {
  provider            = aws.global
  count               = var.environment == "dev" ? 0 : 1
  alarm_name          = "${var.local_name}-cloudfront-acm-expiry"
  namespace           = "AWS/CertificateManager"
  metric_name         = "DaysToExpiry"
  statistic           = "Minimum"
  period              = 86400
  evaluation_periods  = 1
  threshold           = 30
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "missing"
  dimensions          = { CertificateArn = var.aws_acm_certificate_edge.arn }
  alarm_actions       = [var.aws_sns_topic_edge_alert[0].arn]
}

resource "aws_cloudwatch_log_metric_filter" "business" {
  for_each       = var.local_business_filters
  name           = "${var.local_name}-${each.key}"
  log_group_name = aws_cloudwatch_log_group.classified["${each.value.service}/${each.value.type}"].name
  pattern        = lookup(local.external_patterns, each.key, "{ $.metric = \"${each.key}\" }")
  metric_transformation {
    name      = each.key
    namespace = var.local_job_namespace
    value     = each.value.value
  }
}

resource "aws_cloudwatch_metric_alarm" "business" {
  for_each            = { for k, v in var.local_business_filters : k => v if v.threshold > 0 }
  alarm_name          = "${var.local_name}-${each.key}"
  namespace           = var.local_job_namespace
  metric_name         = each.key
  statistic           = each.value.stat
  period              = each.value.period
  evaluation_periods  = 1
  threshold           = each.value.threshold
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = each.value.missing
  alarm_actions       = [contains(["PaymentApiErrorCount", "OtherExternalApiErrorCount", "ExternalApiTimeoutCount", "DbPoolWaitingCount", "DbLockWaitingCount"], each.key) ? var.local_high_topic_arn : var.aws_sns_topic_alert.arn]
  ok_actions          = [contains(["PaymentApiErrorCount", "OtherExternalApiErrorCount", "ExternalApiTimeoutCount", "DbPoolWaitingCount", "DbLockWaitingCount"], each.key) ? var.local_high_topic_arn : var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_metric_alarm" "authorization_failure" {
  count               = var.local_business_enabled ? 1 : 0
  alarm_name          = "${var.local_name}-authorization-failure"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  threshold           = 20
  treat_missing_data  = "notBreaching"
  alarm_actions       = [var.aws_sns_topic_alert.arn]
  lifecycle {
    precondition {
      condition     = var.local_firelens_enabled
      error_message = "Business metrics require the classified log-router image."
    }
  }
  metric_query {
    id          = "rate"
    expression  = "IF(FILL(fail,0)>=10 AND FILL(attempt,0)>0,100*FILL(fail,0)/attempt,0)"
    return_data = true
  }
  dynamic "metric_query" {
    for_each = { fail = "AuthorizationFailureCount", attempt = "AuthorizationAttemptCount" }
    content {
      id = metric_query.key
      metric {
        namespace   = var.local_job_namespace
        metric_name = metric_query.value
        period      = 600
        stat        = "Sum"
      }
    }
  }
}
# OrderCount is evaluated only for complete 30-minute periods from 09:00 to 24:00 JST.

resource "aws_cloudwatch_metric_alarm" "orders" {
  count               = contains(keys(var.local_business_filters), "OrderCount") ? 1 : 0
  alarm_name          = "${var.local_name}-orders-zero"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 1
  threshold           = 1
  treat_missing_data  = "notBreaching"
  alarm_actions       = [var.aws_sns_topic_alert.arn]
  metric_query {
    id          = "businesshours"
    expression  = "IF(HOUR(TIME_SERIES(1))<15,FILL(orders,0),1)"
    return_data = true
  }
  metric_query {
    id = "orders"
    metric {
      namespace   = var.local_job_namespace
      metric_name = "OrderCount"
      period      = 1800
      stat        = "Sum"
    }
  }
}

resource "aws_cloudwatch_log_metric_filter" "application_error" {
  for_each       = var.local_app_errors
  name           = "${var.local_name}-${each.key}-error"
  log_group_name = each.value.name
  pattern        = "{ $.level = \"ERROR\" }"
  metric_transformation {
    name      = "ApplicationErrorCount-${each.key}"
    namespace = var.local_job_namespace
    value     = "1"
  }
}

resource "aws_cloudwatch_metric_alarm" "application_error" {
  for_each            = var.local_app_errors
  alarm_name          = "${var.local_name}-${each.key}-app-errors-critical"
  namespace           = var.local_job_namespace
  metric_name         = "ApplicationErrorCount-${each.key}"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 20
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_log_metric_filter" "browser_error" {
  for_each       = { for k, v in var.local_app_errors : k => v if contains(["www", "admin"], k) }
  name           = "${var.local_name}-${each.key}-browser-error"
  log_group_name = each.value.name
  pattern        = "{ $.metric = \"BrowserErrorCount\" }"
  metric_transformation {
    name      = "BrowserErrorCount-${each.key}"
    namespace = var.local_job_namespace
    value     = "1"
  }
}

resource "aws_cloudwatch_metric_alarm" "browser_error" {
  for_each            = var.browser_error_threshold == null ? {} : aws_cloudwatch_log_metric_filter.browser_error
  alarm_name          = "${var.local_name}-${each.key}-browser-error"
  namespace           = var.local_job_namespace
  metric_name         = "BrowserErrorCount-${each.key}"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = var.browser_error_threshold
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_dashboard" "main" {
  for_each       = var.environment == "prod" ? var.local_dashboard_widgets : {}
  dashboard_name = "${var.environment}-${each.key}"
  dashboard_body = jsonencode({
    widgets = [for i, widget in each.value : {
      type   = "metric"
      x      = 12 * (i % 2)
      y      = 6 * floor(i / 2)
      width  = 12
      height = 6
      properties = {
        title   = widget.title
        metrics = widget.metrics
        stat    = widget.stat
        period  = 300
        region  = "ap-northeast-1"
        view    = "timeSeries"
      }
    }]
  })
}

resource "aws_cloudwatch_metric_alarm" "deploy_5xx" {
  for_each            = var.local_deployment_targets
  alarm_name          = "${var.local_name}-${each.key}-deploy-5xx"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 2
  datapoints_to_alarm = 2
  threshold           = 1
  treat_missing_data  = "notBreaching"
  metric_query {
    id          = "rate"
    expression  = "IF((${join("+", [for m in var.local_deploy_responses[each.key] : "FILL(${m.id},0)" if m.code == "RequestCount"])})>0,100*(${join("+", [for m in var.local_deploy_responses[each.key] : "FILL(${m.id},0)" if m.code == "HTTPCode_Target_5XX_Count"])})/(${join("+", [for m in var.local_deploy_responses[each.key] : "FILL(${m.id},0)" if m.code == "RequestCount"])}),0)"
    return_data = true
  }
  dynamic "metric_query" {
    for_each = { for m in var.local_deploy_responses[each.key] : m.id => m }
    content {
      id = metric_query.key
      metric {
        namespace   = "AWS/ApplicationELB"
        metric_name = metric_query.value.code
        period      = 60
        stat        = "Sum"
        dimensions  = { LoadBalancer = var.aws_lb_main.arn_suffix, TargetGroup = metric_query.value.group }
      }
    }
  }
}

resource "aws_cloudwatch_metric_alarm" "deploy_slow" {
  for_each            = { for k, v in var.local_deployment_targets : k => v if k != "admin" }
  alarm_name          = "${var.local_name}-${each.key}-deploy-slow"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  datapoints_to_alarm = 2
  threshold           = 1
  treat_missing_data  = "notBreaching"
  metric_query {
    id          = "slow"
    expression  = "MAX([${join(",", [for i, x in each.value : "m${i}"])}])"
    return_data = true
  }
  dynamic "metric_query" {
    for_each = { for i, g in each.value : "m${i}" => g }
    content {
      id = metric_query.key
      metric {
        namespace   = "AWS/ApplicationELB"
        metric_name = "TargetResponseTime"
        stat        = "p95"
        period      = 60
        dimensions  = { LoadBalancer = var.aws_lb_main.arn_suffix, TargetGroup = metric_query.value }
      }
    }
  }
}

resource "aws_cloudwatch_log_delivery_source" "cloudfront" {
  provider     = aws.global
  count        = 1
  name         = "${var.local_name}-cloudfront"
  log_type     = "ACCESS_LOGS"
  resource_arn = var.aws_cloudfront_distribution_main.arn
}

resource "aws_cloudwatch_log_delivery_destination" "cloudfront" {
  provider      = aws.global
  count         = 1
  name          = "${var.local_name}-cloudfront-s3"
  output_format = "json"
  delivery_destination_configuration {
    destination_resource_arn = "arn:aws:s3:::${var.bucket_names["logs"]}/cloudfront"
  }
}

resource "aws_cloudwatch_log_delivery" "cloudfront" {
  provider                 = aws.global
  count                    = 1
  delivery_source_name     = aws_cloudwatch_log_delivery_source.cloudfront[0].name
  delivery_destination_arn = aws_cloudwatch_log_delivery_destination.cloudfront[0].arn
  # Do not include cookies, query strings or referrers in access logs.
  record_fields = ["date", "time", "x-edge-location", "c-ip", "cs-method", "cs(Host)", "cs-uri-stem", "sc-status", "time-taken", "x-edge-result-type", "x-edge-request-id"]
}

resource "aws_cloudwatch_log_group" "classified" {
  for_each          = { for entry in flatten([for k, types in var.local_log_types : [for t in types : { service = k, type = t }]]) : "${entry.service}/${entry.type}" => entry if contains(keys(var.local_log_groups), entry.service) }
  name              = "/ec/${var.environment}/${each.key}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_log_group" "guardduty" {
  count             = var.local_guardduty_alert_enabled ? 1 : 0
  name              = "/aws/events/${var.local_name}-guardduty-high"
  retention_in_days = 90
}

resource "aws_cloudwatch_log_resource_policy" "guardduty" {
  count       = var.local_guardduty_alert_enabled ? 1 : 0
  policy_name = "${var.local_name}-guardduty-events"
  policy_document = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = ["events.amazonaws.com", "delivery.logs.amazonaws.com"] }
      Action    = ["logs:CreateLogStream", "logs:PutLogEvents"]
      Resource  = "${aws_cloudwatch_log_group.guardduty[0].arn}:*"
    }]
  })
}

resource "aws_cloudwatch_log_metric_filter" "guardduty" {
  count          = var.local_guardduty_alert_enabled ? 1 : 0
  name           = "${var.local_name}-guardduty-high"
  log_group_name = aws_cloudwatch_log_group.guardduty[0].name
  pattern        = ""
  metric_transformation {
    name      = "HighSeverityFinding"
    namespace = "Nexaluvia/${var.environment}/Security"
    value     = "1"
  }
}

resource "aws_cloudwatch_metric_alarm" "guardduty" {
  count               = var.local_guardduty_alert_enabled ? 1 : 0
  alarm_name          = "${var.local_name}-guardduty-high"
  namespace           = "Nexaluvia/${var.environment}/Security"
  metric_name         = "HighSeverityFinding"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [var.local_high_topic_arn]
}

resource "aws_cloudwatch_log_group" "job_watch" {
  count             = var.local_job_watch_enabled ? 1 : 0
  name              = "/aws/lambda/${var.local_job_watch_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_metric_alarm" "job_watch" {
  for_each            = var.local_job_watch_enabled ? toset(["JobDeadlineWarningCount", "JobDeadlineExceededCount", "JobWatchHeartbeat"]) : toset([])
  alarm_name          = "${var.local_job_watch_name}-${each.key}"
  namespace           = var.local_job_namespace
  metric_name         = each.key
  statistic           = "Sum"
  period              = each.key == "JobWatchHeartbeat" ? 900 : 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = each.key == "JobWatchHeartbeat" ? "LessThanThreshold" : "GreaterThanOrEqualToThreshold"
  treat_missing_data  = each.key == "JobWatchHeartbeat" ? "breaching" : "notBreaching"
  alarm_actions       = [each.key == "JobWatchHeartbeat" ? var.local_high_topic_arn : var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_log_group" "workflow" {
  for_each          = var.local_job_workflows
  name              = "/aws/vendedlogs/states/${var.environment}-jn-${each.key}"
  retention_in_days = 14
}

resource "aws_cloudwatch_metric_alarm" "job_dlq" {
  count               = length(var.local_job_schedules) > 0 ? 1 : 0
  alarm_name          = "${var.local_name}-job-dlq"
  namespace           = "AWS/SQS"
  metric_name         = "ApproximateNumberOfMessagesVisible"
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { QueueName = var.aws_sqs_queue_job_dlq[0].name }
  alarm_actions       = [var.local_high_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "job_failure" {
  for_each            = var.aws_sfn_state_machine_jobnet
  alarm_name          = "${var.environment}-jn-${each.key}-failed"
  namespace           = "AWS/States"
  metric_name         = "ExecutionsFailed"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { StateMachineArn = each.value.arn }
  alarm_actions       = [var.local_high_topic_arn]
}

resource "aws_cloudwatch_log_group" "main" {
  for_each          = var.local_services
  name              = "/ecs/${var.local_name}/${each.key}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_metric_alarm" "latency" {
  alarm_name          = "${var.local_name}-alb-p95"
  namespace           = "AWS/ApplicationELB"
  metric_name         = "TargetResponseTime"
  extended_statistic  = "p95"
  period              = 60
  evaluation_periods  = 5
  threshold           = 1
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { LoadBalancer = var.aws_lb_main.arn_suffix }
  alarm_actions       = [var.aws_sns_topic_alert.arn]
  ok_actions          = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_metric_alarm" "errors" {
  alarm_name          = "${var.local_name}-alb-5xx"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  threshold           = 1
  treat_missing_data  = "notBreaching"
  alarm_actions       = [var.aws_sns_topic_alert.arn]
  ok_actions          = [var.aws_sns_topic_alert.arn]
  metric_query {
    id          = "rate"
    expression  = "IF(requests >= 10, 100 * FILL(errors, 0) / requests, 0)"
    label       = "Target HTTP 5xx percent"
    return_data = true
  }
  metric_query {
    id = "errors"
    metric {
      namespace   = "AWS/ApplicationELB"
      metric_name = "HTTPCode_Target_5XX_Count"
      period      = 300
      stat        = "Sum"
      dimensions  = { LoadBalancer = var.aws_lb_main.arn_suffix }
    }
  }
  metric_query {
    id = "requests"
    metric {
      namespace   = "AWS/ApplicationELB"
      metric_name = "RequestCount"
      period      = 300
      stat        = "Sum"
      dimensions  = { LoadBalancer = var.aws_lb_main.arn_suffix }
    }
  }
}

resource "aws_cloudwatch_metric_alarm" "ecs_cpu" {
  for_each            = var.local_active_services
  alarm_name          = "${var.local_name}-${each.key}-cpu"
  namespace           = "AWS/ECS"
  metric_name         = "CPUUtilization"
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 90
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "missing"
  dimensions          = { ClusterName = var.aws_ecs_cluster_main.name, ServiceName = var.aws_ecs_service_main[each.key].name }
  alarm_actions       = [var.local_high_topic_arn]
  ok_actions          = [var.local_high_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "ecs_memory" {
  for_each            = var.local_active_services
  alarm_name          = "${var.local_name}-${each.key}-memory"
  namespace           = "AWS/ECS"
  metric_name         = "MemoryUtilization"
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 90
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "missing"
  dimensions          = { ClusterName = var.aws_ecs_cluster_main.name, ServiceName = each.key }
  alarm_actions       = [var.local_high_topic_arn]
  ok_actions          = [var.local_high_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "elb_errors" {
  alarm_name          = "${var.local_name}-elb-5xx"
  namespace           = "AWS/ApplicationELB"
  metric_name         = "HTTPCode_ELB_5XX_Count"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { LoadBalancer = var.aws_lb_main.arn_suffix }
  alarm_actions       = [var.aws_sns_topic_alert.arn]
  ok_actions          = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_metric_alarm" "vpn" {
  count               = var.vpn_id == null || var.environment == "dev" ? 0 : 1
  alarm_name          = "${var.local_name}-vpn-down"
  namespace           = "AWS/VPN"
  metric_name         = "TunnelState"
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 3
  threshold           = 1
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "missing"
  dimensions          = { VpnId = var.vpn_id }
  alarm_actions       = [var.aws_sns_topic_alert.arn]
  ok_actions          = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_metric_alarm" "utilization_warn" {
  for_each            = var.local_utilization_warnings
  alarm_name          = "${var.local_name}-${each.key}-warn"
  namespace           = "AWS/ECS"
  metric_name         = "${each.value.metric}Utilization"
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 70
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "missing"
  dimensions          = { ClusterName = var.local_name, ServiceName = each.value.service }
}

resource "aws_cloudwatch_composite_alarm" "utilization_warn" {
  for_each      = var.local_utilization_warnings
  alarm_name    = "${var.local_name}-${each.key}-warn-only"
  alarm_rule    = "ALARM(\"${aws_cloudwatch_metric_alarm.utilization_warn[each.key].alarm_name}\") AND OK(\"${each.value.metric == "CPU" ? aws_cloudwatch_metric_alarm.ecs_cpu[each.value.service].alarm_name : aws_cloudwatch_metric_alarm.ecs_memory[each.value.service].alarm_name}\")"
  alarm_actions = [var.aws_sns_topic_alert.arn]
  ok_actions    = [var.aws_sns_topic_alert.arn]
}

resource "aws_cloudwatch_log_group" "operator_control" {
  count             = var.enable_operator_control ? 1 : 0
  name              = "/aws/lambda/${var.local_operator_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_log_group" "screen_maintenance" {
  count             = var.local_screen_maintenance_enabled ? 1 : 0
  name              = "/aws/lambda/${var.local_screen_maintenance_name}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_log_group" "security_event" {
  count             = var.local_security_enabled ? 1 : 0
  name              = "/aws/lambda/${var.local_name}-security-events"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_metric_alarm" "synthetics" {
  for_each            = var.aws_synthetics_canary_main
  alarm_name          = "${var.local_name}-canary-${each.key}"
  namespace           = "CloudWatchSynthetics"
  metric_name         = "SuccessPercent"
  statistic           = "Average"
  period              = var.local_canaries[each.key].minutes * 60
  evaluation_periods  = 3
  datapoints_to_alarm = 3
  threshold           = 100
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  dimensions          = { CanaryName = each.value.name }
  alarm_actions       = [each.key == "admin-login" ? var.aws_sns_topic_alert.arn : var.local_high_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "singapore_canary" {
  provider            = aws.singapore
  for_each            = var.aws_synthetics_canary_singapore
  alarm_name          = "${var.local_name}-canary-${each.key}"
  namespace           = "CloudWatchSynthetics"
  metric_name         = "SuccessPercent"
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 3
  datapoints_to_alarm = 3
  threshold           = 100
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  dimensions          = { CanaryName = each.value.name }
  alarm_actions       = [var.aws_sns_topic_singapore_canary[0].arn]
}

resource "aws_cloudwatch_log_group" "job" {
  for_each          = var.local_jobs
  name              = "/ecs/${var.local_name}/${each.key}"
  retention_in_days = 14
  kms_key_id        = var.data_key_arn
}

resource "aws_cloudwatch_log_group" "waf" {
  provider          = aws.global
  name              = "aws-waf-logs-${var.local_name}"
  retention_in_days = 365
}

resource "aws_cloudwatch_log_group" "approval_access" {
  count             = var.local_approval_enabled ? 1 : 0
  name              = "/ec/${var.environment}/approval/api-access"
  retention_in_days = 365
  kms_key_id        = var.data_key_arn
}
