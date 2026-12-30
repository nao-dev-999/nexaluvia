locals {
  replicated_buckets = var.environment == "prod" ? toset(["images", "files", "archive", "oplogs"]) : toset([])
}

locals {
  # Expire after the end of the order month plus ten years.
  archive_order_expirations = { for month in var.archive_order_months : month =>
    format("%04d-%02d-01", tonumber(substr(month, 0, 4)) + 10 + (substr(month, 5, 2) == "12" ? 1 : 0), substr(month, 5, 2) == "12" ? 1 : tonumber(substr(month, 5, 2)) + 1)
  }
}

locals {
  name = "ec-${var.environment}"
}

locals {
  malware_buckets = var.enable_malware_scan ? {
    images = ["products/"]
    files  = ["import/products/", "import/prices/"]
  } : {}
  malware_rule_arn = "arn:aws:events:ap-northeast-1:${var.account_id}:rule/DO-NOT-DELETE-AmazonGuardDutyMalwareProtectionS3*"
}

locals {
  data_alarm_specs = merge(
    { for i, v in module.rds.aws_rds_cluster_instance_main : "db-${i}-cpu" => { namespace = "AWS/RDS", metric = "CPUUtilization", threshold = 90, comparison = "GreaterThanOrEqualToThreshold", periods = 5, statistic = "Average", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i, v in module.rds.aws_rds_cluster_instance_main : "db-${i}-connections" => { namespace = "AWS/RDS", metric = "DatabaseConnections", threshold = 240, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i in range(var.config.cache_count) : "cache-${i}-memory" => { namespace = "AWS/ElastiCache", metric = "DatabaseMemoryUsagePercentage", threshold = 80, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { CacheClusterId = format("%s-%03d", module.elasticache.aws_elasticache_replication_group_main.id, i + 1), CacheNodeId = "0001" } } },
    { for i, v in module.rds.aws_rds_cluster_instance_main : "db-${i}-deadlocks" => { namespace = "AWS/RDS", metric = "Deadlocks", threshold = 1, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Sum", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i, v in module.rds.aws_rds_cluster_instance_main : "db-${i}-memory" => { namespace = "AWS/RDS", metric = "FreeableMemory", threshold = 1073741824, comparison = "LessThanThreshold", periods = 5, statistic = "Minimum", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i, v in module.rds.aws_rds_cluster_instance_main : "db-${i}-cpu-warn" => { namespace = "AWS/RDS", metric = "CPUUtilization", threshold = 70, comparison = "GreaterThanOrEqualToThreshold", periods = 5, statistic = "Average", dimensions = { DBInstanceIdentifier = v.identifier } } },
    { for i, v in module.rds.aws_rds_cluster_instance_main : "db-${i}-memory-warn" => { namespace = "AWS/RDS", metric = "FreeableMemory", threshold = 2147483648, comparison = "LessThanThreshold", periods = 5, statistic = "Minimum", dimensions = { DBInstanceIdentifier = v.identifier } } },
    {
      search_yellow           = { namespace = "AWS/ES", metric = "ClusterStatus.yellow", threshold = 1, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { DomainName = module.opensearch.aws_opensearch_domain_main.domain_name, ClientId = var.account_id } }
      search_storage_critical = { namespace = "AWS/ES", metric = "FreeStorageSpace", threshold = 2048, comparison = "LessThanThreshold", periods = 5, statistic = "Minimum", dimensions = { DomainName = module.opensearch.aws_opensearch_domain_main.domain_name, ClientId = var.account_id } }
      search_storage          = { namespace = "AWS/ES", metric = "FreeStorageSpace", threshold = 5120, comparison = "LessThanOrEqualToThreshold", periods = 5, statistic = "Minimum", dimensions = { DomainName = module.opensearch.aws_opensearch_domain_main.domain_name, ClientId = var.account_id } }
      search                  = { namespace = "AWS/ES", metric = "ClusterStatus.red", threshold = 1, comparison = "GreaterThanOrEqualToThreshold", periods = 1, statistic = "Maximum", dimensions = { DomainName = module.opensearch.aws_opensearch_domain_main.domain_name, ClientId = var.account_id } }
    }
  )
}
