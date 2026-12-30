resource "aws_elasticache_subnet_group" "main" {
  name       = var.local_name
  subnet_ids = var.network.subnets.data
}

resource "aws_elasticache_parameter_group" "main" {
  name   = var.local_name
  family = "valkey8"
  parameter {
    name  = "maxmemory-policy"
    value = "volatile-ttl"
  }
}

resource "aws_elasticache_replication_group" "main" {
  replication_group_id       = var.local_name
  description                = "Private session cache"
  engine                     = "valkey"
  engine_version             = "8.0"
  node_type                  = var.config.cache_class
  num_cache_clusters         = var.config.cache_count
  automatic_failover_enabled = var.config.cache_count > 1
  multi_az_enabled           = var.config.cache_count > 1
  parameter_group_name       = aws_elasticache_parameter_group.main.name
  subnet_group_name          = aws_elasticache_subnet_group.main.name
  security_group_ids         = [var.network.sg_ids.cache]
  at_rest_encryption_enabled = true
  kms_key_id                 = var.key_arn
  transit_encryption_enabled = true
  transit_encryption_mode    = "required"
  user_group_ids             = [var.cache_user_group_id]
  snapshot_retention_limit   = 0
}
