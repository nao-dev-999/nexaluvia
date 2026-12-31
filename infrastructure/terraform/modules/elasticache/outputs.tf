output "aws_elasticache_replication_group_main" {
  value = { id = aws_elasticache_replication_group.main.id, primary_endpoint_address = aws_elasticache_replication_group.main.primary_endpoint_address }
}
