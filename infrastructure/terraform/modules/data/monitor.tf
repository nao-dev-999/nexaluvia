variable "alert_topic_arn" {
  type    = string
  default = null
}
locals {
  data_alarm_specs = merge(
    { for i, v in aws_rds_cluster_instance.main : "db-${i}-cpu" => { namespace = "AWS/RDS", metric = "CPUUtilization", threshold = 80, comparison = "GreaterThanOrEqualToThreshold", periods = 10, statistic = "Average", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i, v in aws_rds_cluster_instance.main : "db-${i}-connections" => { namespace = "AWS/RDS", metric = "DatabaseConnections", threshold = 240, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i in range(var.config.cache_count) : "cache-${i}-memory" => { namespace = "AWS/ElastiCache", metric = "DatabaseMemoryUsagePercentage", threshold = 80, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { CacheClusterId = format("%s-%03d", aws_elasticache_replication_group.main.id, i + 1) } } },
    { for i, v in aws_rds_cluster_instance.main : "db-${i}-deadlocks" => { namespace = "AWS/RDS", metric = "Deadlocks", threshold = 1, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Sum", dimensions = { DBInstanceIdentifier = v.identifier } } },
    {
      search_storage = { namespace = "AWS/ES", metric = "FreeStorageSpace", threshold = 5120, comparison = "LessThanOrEqualToThreshold", periods = 5, statistic = "Minimum", dimensions = { DomainName = aws_opensearch_domain.main.domain_name, ClientId = var.account_id } }
      search         = { namespace = "AWS/ES", metric = "ClusterStatus.red", threshold = 1, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { DomainName = aws_opensearch_domain.main.domain_name, ClientId = var.account_id } }
    }
  )
}
resource "aws_cloudwatch_metric_alarm" "data" {
  for_each            = local.data_alarm_specs
  alarm_name          = "${local.name}-${each.key}"
  namespace           = each.value.namespace
  metric_name         = each.value.metric
  statistic           = each.value.statistic
  period              = 60
  evaluation_periods  = each.value.periods
  threshold           = each.value.threshold
  comparison_operator = each.value.comparison
  dimensions          = each.value.dimensions
  treat_missing_data  = "notBreaching"
  alarm_actions       = var.alert_topic_arn == null ? [] : [var.alert_topic_arn]
  ok_actions          = var.alert_topic_arn == null ? [] : [var.alert_topic_arn]
}
