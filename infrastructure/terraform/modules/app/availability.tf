locals {
  availability_groups = var.environment == "dev" ? {} : { for k, g in aws_lb_target_group.main : k => g.arn_suffix }
  active_services     = var.environment == "dev" ? {} : local.services
}
resource "aws_cloudwatch_metric_alarm" "target_unhealthy" {
  for_each            = local.availability_groups
  alarm_name          = "${local.name}-${each.key}-unhealthy-targets"
  namespace           = "AWS/ApplicationELB"
  metric_name         = "UnHealthyHostCount"
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 2
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { LoadBalancer = aws_lb.main.arn_suffix, TargetGroup = each.value }
  alarm_actions       = [aws_sns_topic.alert.arn]
}
resource "aws_cloudwatch_metric_alarm" "tasks_zero" {
  for_each            = local.active_services
  alarm_name          = "${local.name}-${each.key}-tasks-zero"
  namespace           = "ECS/ContainerInsights"
  metric_name         = "RunningTaskCount"
  statistic           = "Minimum"
  period              = 60
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 1
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  dimensions          = { ClusterName = aws_ecs_cluster.main.name, ServiceName = each.key }
  alarm_actions       = var.config.shutdown ? [] : [aws_sns_topic.alert.arn]
}
resource "aws_cloudwatch_metric_alarm" "task_shortage" {
  for_each            = local.active_services
  alarm_name          = "${local.name}-${each.key}-task-shortage"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 5
  datapoints_to_alarm = 3
  threshold           = 0
  treat_missing_data  = "missing"
  alarm_actions       = var.config.shutdown ? [] : [aws_sns_topic.alert.arn]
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
        dimensions  = { ClusterName = aws_ecs_cluster.main.name, ServiceName = each.key }
      }
    }
  }
}
resource "aws_cloudwatch_metric_alarm" "acm" {
  count               = var.environment == "dev" ? 0 : 1
  alarm_name          = "${local.name}-alb-acm-expiry"
  namespace           = "AWS/CertificateManager"
  metric_name         = "DaysToExpiry"
  statistic           = "Minimum"
  period              = 86400
  evaluation_periods  = 1
  threshold           = 30
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "missing"
  dimensions          = { CertificateArn = aws_acm_certificate.alb.arn }
  alarm_actions       = [aws_sns_topic.alert.arn]
}
resource "aws_sns_topic" "edge_alert" {
  provider          = aws.global
  count             = var.environment == "dev" ? 0 : 1
  name              = "${local.name}-edge-alert"
  kms_master_key_id = aws_kms_key.edge_alert[0].arn
}
resource "aws_sns_topic_subscription" "edge_alert" {
  provider  = aws.global
  for_each  = var.environment == "dev" ? toset([]) : var.alert_emails
  topic_arn = aws_sns_topic.edge_alert[0].arn
  protocol  = "email"
  endpoint  = each.value
}
resource "aws_cloudwatch_metric_alarm" "edge_acm" {
  provider            = aws.global
  count               = var.environment == "dev" ? 0 : 1
  alarm_name          = "${local.name}-cloudfront-acm-expiry"
  namespace           = "AWS/CertificateManager"
  metric_name         = "DaysToExpiry"
  statistic           = "Minimum"
  period              = 86400
  evaluation_periods  = 1
  threshold           = 30
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "missing"
  dimensions          = { CertificateArn = aws_acm_certificate.edge.arn }
  alarm_actions       = [aws_sns_topic.edge_alert[0].arn]
}

resource "aws_kms_key" "edge_alert" {
  provider                = aws.global
  count                   = var.environment == "dev" ? 0 : 1
  description             = "${local.name} edge alert encryption"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = ["kms:Decrypt", "kms:GenerateDataKey*"], Resource = "*" }
    ]
  })
}
resource "aws_sns_topic_policy" "edge_alert" {
  provider = aws.global
  count    = var.environment == "dev" ? 0 : 1
  arn      = aws_sns_topic.edge_alert[0].arn
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "sns:*", Resource = aws_sns_topic.edge_alert[0].arn },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = "sns:Publish", Resource = aws_sns_topic.edge_alert[0].arn, Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } } }
    ]
  })
}
