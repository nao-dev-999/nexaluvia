output "endpoints" {
  value = {
    database        = module.rds.aws_rds_cluster_main.endpoint
    database_reader = module.rds.aws_rds_cluster_main.reader_endpoint
    cache           = module.elasticache.aws_elasticache_replication_group_main.primary_endpoint_address
    search          = module.opensearch.aws_opensearch_domain_main.endpoint
  }
}

output "bucket_names" { value = { for k, b in module.s3.aws_s3_bucket_main : k => b.id } }
