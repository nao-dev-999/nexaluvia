variable "enable_business_metrics" {
  type    = bool
  default = false
}
variable "login_failure_threshold" {
  type    = number
  default = null
}
variable "browser_error_threshold" {
  type    = number
  default = null
}
locals {
  business_enabled = var.enable_business_metrics && var.environment != "dev"
  business_metrics = merge({
    OldestPendingMailAge          = { service = "batch", type = "app", threshold = 1800, stat = "Maximum", period = 300, missing = "missing", value = "$.value" }
    ConcurrencyLimitExceededCount = { service = "api", type = "app", threshold = 1, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    PaymentApiErrorCount          = { service = "api", type = "external", threshold = 5, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    OtherExternalApiErrorCount    = { service = "api", type = "external", threshold = 5, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    ExternalApiTimeoutCount       = { service = "api", type = "external", threshold = 10, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    DbPoolUsagePercent            = { service = "api", type = "db", threshold = 80, stat = "Maximum", period = 300, missing = "missing", value = "$.value" }
    DbPoolWaitingCount            = { service = "api", type = "db", threshold = 1, stat = "Maximum", period = 60, missing = "missing", value = "$.value" }
    DbLockWaitingCount            = { service = "api", type = "db", threshold = 10, stat = "Maximum", period = 60, missing = "missing", value = "$.value" }
    DbTransactionAge              = { service = "api", type = "db", threshold = 1000000000, stat = "Maximum", period = 300, missing = "missing", value = "$.value" }
    ExpectedFileLateCount         = { service = "batch", type = "app", threshold = 1, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    AdmissionControlStartedCount  = { service = "www", type = "app", threshold = 1, stat = "Sum", period = 60, missing = "notBreaching", value = "1" }
    AuthorizationFailureCount     = { service = "api", type = "external", threshold = 0, stat = "Sum", period = 600, missing = "notBreaching", value = "1" }
    AuthorizationAttemptCount     = { service = "api", type = "external", threshold = 0, stat = "Sum", period = 600, missing = "notBreaching", value = "1" }
    LoginFailureCount             = { service = "api", type = "app", threshold = coalesce(var.login_failure_threshold, 0), stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    }, var.environment != "stg" ? {
    OrderCount = { service = "api", type = "app", threshold = 0, stat = "Sum", period = 1800, missing = "breaching", value = "1" }
  } : {})
  external_patterns = {
    AuthorizationAttemptCount  = "{ $.event = \"end\" && $.system = \"IF0001\" && $.operation = \"与信\" }"
    AuthorizationFailureCount  = "{ $.event = \"end\" && $.system = \"IF0001\" && $.operation = \"与信\" && ($.result = \"failure\" || $.result = \"timeout\") }"
    PaymentApiErrorCount       = "{ $.event = \"end\" && $.system = \"IF0001\" && ($.level = \"WARN\" || $.level = \"ERROR\") }"
    OtherExternalApiErrorCount = "{ $.event = \"end\" && $.system != \"IF0001\" && ($.level = \"WARN\" || $.level = \"ERROR\") }"
    ExternalApiTimeoutCount    = "{ $.event = \"end\" && $.result = \"timeout\" }"
  }
  business_filters = { for k, v in local.business_metrics : k => v if local.business_enabled && contains(keys(aws_cloudwatch_log_group.classified), "${v.service}/${v.type}") }
  app_errors       = local.business_enabled ? { for k, v in aws_cloudwatch_log_group.classified : split("/", k)[0] => v if endswith(k, "/app") && contains(["www", "admin", "api", "batch"], split("/", k)[0]) } : {}
}
# Contract: logger emits JSON {"logType":"app|external|db", "metric":"...", "value":number}.
# Disabled until application producers and synthetic test events match the contract.
resource "aws_cloudwatch_log_metric_filter" "business" {
  for_each       = local.business_filters
  name           = "${local.name}-${each.key}"
  log_group_name = aws_cloudwatch_log_group.classified["${each.value.service}/${each.value.type}"].name
  pattern        = lookup(local.external_patterns, each.key, "{ $.metric = \"${each.key}\" }")
  metric_transformation {
    name      = each.key
    namespace = local.job_namespace
    value     = each.value.value
  }
}
resource "aws_cloudwatch_metric_alarm" "business" {
  for_each            = { for k, v in local.business_filters : k => v if v.threshold > 0 }
  alarm_name          = "${local.name}-${each.key}"
  namespace           = local.job_namespace
  metric_name         = each.key
  statistic           = each.value.stat
  period              = each.value.period
  evaluation_periods  = 1
  threshold           = each.value.threshold
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = each.value.missing
  alarm_actions       = [contains(["PaymentApiErrorCount", "OtherExternalApiErrorCount", "ExternalApiTimeoutCount", "DbPoolWaitingCount", "DbLockWaitingCount"], each.key) ? local.high_topic_arn : aws_sns_topic.alert.arn]
  ok_actions          = [contains(["PaymentApiErrorCount", "OtherExternalApiErrorCount", "ExternalApiTimeoutCount", "DbPoolWaitingCount", "DbLockWaitingCount"], each.key) ? local.high_topic_arn : aws_sns_topic.alert.arn]
}
resource "aws_cloudwatch_metric_alarm" "authorization_failure" {
  count               = local.business_enabled ? 1 : 0
  alarm_name          = "${local.name}-authorization-failure"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  threshold           = 20
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alert.arn]
  lifecycle {
    precondition {
      condition     = local.firelens_enabled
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
        namespace   = local.job_namespace
        metric_name = metric_query.value
        period      = 600
        stat        = "Sum"
      }
    }
  }
}
# OrderCount is evaluated only for complete 30-minute periods from 09:00 to 24:00 JST.
resource "aws_cloudwatch_metric_alarm" "orders" {
  count               = contains(keys(local.business_filters), "OrderCount") ? 1 : 0
  alarm_name          = "${local.name}-orders-zero"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 1
  threshold           = 1
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alert.arn]
  metric_query {
    id          = "businesshours"
    expression  = "IF(HOUR(TIME_SERIES(1))<15,FILL(orders,0),1)"
    return_data = true
  }
  metric_query {
    id = "orders"
    metric {
      namespace   = local.job_namespace
      metric_name = "OrderCount"
      period      = 1800
      stat        = "Sum"
    }
  }
}
resource "aws_cloudwatch_log_metric_filter" "application_error" {
  for_each       = local.app_errors
  name           = "${local.name}-${each.key}-error"
  log_group_name = each.value.name
  pattern        = "{ $.level = \"ERROR\" }"
  metric_transformation {
    name      = "ApplicationErrorCount-${each.key}"
    namespace = local.job_namespace
    value     = "1"
  }
}
resource "aws_cloudwatch_metric_alarm" "application_error" {
  for_each            = local.app_errors
  alarm_name          = "${local.name}-${each.key}-app-errors-critical"
  namespace           = local.job_namespace
  metric_name         = "ApplicationErrorCount-${each.key}"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 20
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alert.arn]
}

resource "aws_cloudwatch_log_metric_filter" "browser_error" {
  for_each       = { for k, v in local.app_errors : k => v if contains(["www", "admin"], k) }
  name           = "${local.name}-${each.key}-browser-error"
  log_group_name = each.value.name
  pattern        = "{ $.metric = \"BrowserErrorCount\" }"
  metric_transformation {
    name      = "BrowserErrorCount-${each.key}"
    namespace = local.job_namespace
    value     = "1"
  }
}
resource "aws_cloudwatch_metric_alarm" "browser_error" {
  for_each            = var.browser_error_threshold == null ? {} : aws_cloudwatch_log_metric_filter.browser_error
  alarm_name          = "${local.name}-${each.key}-browser-error"
  namespace           = local.job_namespace
  metric_name         = "BrowserErrorCount-${each.key}"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = var.browser_error_threshold
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alert.arn]
}
