locals {
  deployment_targets = { for k, groups in {
    www   = [aws_lb_target_group.main["www"].arn_suffix, try(aws_lb_target_group.alternate["www"].arn_suffix, "")]
    admin = [aws_lb_target_group.main["admin"].arn_suffix]
    api = [
      aws_lb_target_group.main["api"].arn_suffix, try(aws_lb_target_group.alternate["api"].arn_suffix, ""),
      aws_lb_target_group.main["webhook"].arn_suffix, try(aws_lb_target_group.alternate["webhook"].arn_suffix, "")
    ]
  } : k => groups if var.environment != "dev" }
  deploy_responses = { for k, groups in local.deployment_targets : k => flatten([
    for i, g in groups : [for code in ["RequestCount", "HTTPCode_Target_5XX_Count"] : {
      id = "m${i}_${code == "RequestCount" ? "req" : "err"}", group = g, code = code
    }]
  ]) }
}
resource "aws_cloudwatch_metric_alarm" "deploy_5xx" {
  for_each            = local.deployment_targets
  alarm_name          = "${local.name}-${each.key}-deploy-5xx"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 2
  datapoints_to_alarm = 2
  threshold           = 1
  treat_missing_data  = "notBreaching"
  metric_query {
    id          = "rate"
    expression  = "IF((${join("+", [for m in local.deploy_responses[each.key] : "FILL(${m.id},0)" if m.code == "RequestCount"])})>0,100*(${join("+", [for m in local.deploy_responses[each.key] : "FILL(${m.id},0)" if m.code == "HTTPCode_Target_5XX_Count"])})/(${join("+", [for m in local.deploy_responses[each.key] : "FILL(${m.id},0)" if m.code == "RequestCount"])}),0)"
    return_data = true
  }
  dynamic "metric_query" {
    for_each = { for m in local.deploy_responses[each.key] : m.id => m }
    content {
      id = metric_query.key
      metric {
        namespace   = "AWS/ApplicationELB"
        metric_name = metric_query.value.code
        period      = 60
        stat        = "Sum"
        dimensions  = { LoadBalancer = aws_lb.main.arn_suffix, TargetGroup = metric_query.value.group }
      }
    }
  }
}
resource "aws_cloudwatch_metric_alarm" "deploy_slow" {
  for_each            = { for k, v in local.deployment_targets : k => v if k != "admin" }
  alarm_name          = "${local.name}-${each.key}-deploy-slow"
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
        dimensions  = { LoadBalancer = aws_lb.main.arn_suffix, TargetGroup = metric_query.value }
      }
    }
  }
}
