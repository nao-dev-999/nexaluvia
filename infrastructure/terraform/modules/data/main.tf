variable "environment" { type = string }
variable "config" { type = any }
variable "network" { type = any }
variable "key_arn" { type = string }
variable "account_id" { type = string }
variable "bucket_prefix" { type = string }
variable "aurora_engine_version" {
  type = string
  validation {
    condition     = can(regex("^17[.]", var.aurora_engine_version))
    error_message = "Use an available Aurora PostgreSQL 17 minor version."
  }
}
variable "final_snapshot_identifier" { type = string }
variable "cache_user_group_id" { type = string }
variable "search_role_arns" { type = set(string) }
locals {
  name    = "ec-${var.environment}"
  buckets = toset(["images", "static", "files", "archive", "oplogs", "logs", "alb-logs", "waf-logs"])
}
resource "aws_db_subnet_group" "main" {
  name       = local.name
  subnet_ids = var.network.subnets.data
}
resource "aws_rds_cluster_parameter_group" "main" {
  name   = local.name
  family = "aurora-postgresql17"
  dynamic "parameter" {
    for_each = {
      "rds.force_ssl"                   = "1"
      timezone                          = "UTC"
      log_min_duration_statement        = "1000"
      log_parameter_max_length          = "0"
      log_parameter_max_length_on_error = "0"
      "pgaudit.log"                     = "none"
    }
    content {
      name         = parameter.key
      value        = parameter.value
      apply_method = "immediate"
    }
  }
  parameter {
    name         = "rds.logical_replication"
    value        = "0"
    apply_method = "pending-reboot"
  }
  parameter {
    name         = "shared_preload_libraries"
    value        = "pg_stat_statements,pgaudit"
    apply_method = "pending-reboot"
  }
}
resource "aws_rds_cluster" "main" {
  cluster_identifier              = local.name
  engine                          = "aurora-postgresql"
  engine_version                  = var.aurora_engine_version
  database_name                   = "ec"
  master_username                 = "ec_admin"
  manage_master_user_password     = true
  master_user_secret_kms_key_id   = var.key_arn
  storage_encrypted               = true
  kms_key_id                      = var.key_arn
  db_subnet_group_name            = aws_db_subnet_group.main.name
  db_cluster_parameter_group_name = aws_rds_cluster_parameter_group.main.name
  vpc_security_group_ids          = [var.network.sg_ids.db]
  backup_retention_period         = var.config.backup_days
  deletion_protection             = var.config.deletion_protection
  skip_final_snapshot             = false
  final_snapshot_identifier       = var.final_snapshot_identifier
  enabled_cloudwatch_logs_exports = ["postgresql"]
  depends_on                      = [aws_cloudwatch_log_group.postgresql]
  lifecycle { prevent_destroy = true }
}
resource "aws_rds_cluster_instance" "main" {
  count                           = var.config.db_count
  identifier                      = "${local.name}-${count.index + 1}"
  cluster_identifier              = aws_rds_cluster.main.id
  instance_class                  = var.config.db_class
  engine                          = aws_rds_cluster.main.engine
  engine_version                  = aws_rds_cluster.main.engine_version
  publicly_accessible             = false
  auto_minor_version_upgrade      = false
  monitoring_interval             = 60
  monitoring_role_arn             = aws_iam_role.rds_monitor.arn
  db_subnet_group_name            = aws_db_subnet_group.main.name
  performance_insights_enabled    = true
  performance_insights_kms_key_id = var.key_arn
}
resource "aws_elasticache_subnet_group" "main" {
  name       = local.name
  subnet_ids = var.network.subnets.data
}
resource "aws_elasticache_parameter_group" "main" {
  name   = local.name
  family = "valkey8"
  parameter {
    name  = "maxmemory-policy"
    value = "volatile-ttl"
  }
}
resource "aws_elasticache_replication_group" "main" {
  replication_group_id       = local.name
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
resource "aws_opensearch_domain" "main" {
  domain_name    = local.name
  engine_version = "OpenSearch_3.0"
  cluster_config {
    instance_type          = var.config.search_class
    instance_count         = var.config.search_count
    zone_awareness_enabled = var.config.search_count > 1
    dynamic "zone_awareness_config" {
      for_each = var.config.search_count > 1 ? [1] : []
      content { availability_zone_count = 2 }
    }
  }
  ebs_options {
    ebs_enabled = true
    volume_type = "gp3"
    volume_size = 20
  }
  vpc_options {
    subnet_ids         = slice(var.network.subnets.data, 0, var.config.search_count > 1 ? 2 : 1)
    security_group_ids = [var.network.sg_ids.search]
  }
  encrypt_at_rest {
    enabled    = true
    kms_key_id = var.key_arn
  }
  node_to_node_encryption { enabled = true }
  domain_endpoint_options {
    enforce_https       = true
    tls_security_policy = "Policy-Min-TLS-1-2-2019-07"
  }
  access_policies = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { AWS = sort(tolist(var.search_role_arns)) }
      Action    = "es:ESHttp*"
      Resource  = "arn:aws:es:ap-northeast-1:${var.account_id}:domain/${local.name}/*"
    }]
  })
  lifecycle { prevent_destroy = true }
}
resource "aws_s3_bucket" "main" {
  for_each            = local.buckets
  bucket              = each.key == "waf-logs" ? "aws-waf-logs-${var.bucket_prefix}-${var.environment}" : "${var.bucket_prefix}-${var.environment}-${each.key}"
  object_lock_enabled = each.key == "oplogs" && var.environment != "dev"
  lifecycle { prevent_destroy = true }
}
resource "aws_s3_bucket_public_access_block" "main" {
  for_each                = aws_s3_bucket.main
  bucket                  = each.value.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}
resource "aws_s3_bucket_ownership_controls" "main" {
  for_each = aws_s3_bucket.main
  bucket   = each.value.id
  rule { object_ownership = "BucketOwnerEnforced" }
}
resource "aws_s3_bucket_server_side_encryption_configuration" "main" {
  for_each = aws_s3_bucket.main
  bucket   = each.value.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = contains(["images", "static", "alb-logs"], each.key) ? "AES256" : "aws:kms"
      kms_master_key_id = contains(["images", "static", "alb-logs"], each.key) ? null : var.key_arn
    }
  }
}
resource "aws_s3_bucket_versioning" "main" {
  for_each = { for k, v in aws_s3_bucket.main : k => v if contains(["images", "files", "archive", "oplogs"], k) }
  bucket   = each.value.id
  versioning_configuration { status = "Enabled" }
}
resource "aws_s3_bucket_object_lock_configuration" "oplogs" {
  count  = var.environment == "dev" ? 0 : 1
  bucket = aws_s3_bucket.main["oplogs"].id
  rule {
    default_retention {
      mode  = "COMPLIANCE"
      years = var.environment == "prod" ? 5 : null
      days  = var.environment == "prod" ? null : 1
    }
  }
  depends_on = [aws_s3_bucket_versioning.main]
}
output "endpoints" {
  value = {
    database        = aws_rds_cluster.main.endpoint
    database_reader = aws_rds_cluster.main.reader_endpoint
    cache           = aws_elasticache_replication_group.main.primary_endpoint_address
    search          = aws_opensearch_domain.main.endpoint
  }
}
output "bucket_names" { value = { for k, b in aws_s3_bucket.main : k => b.id } }

resource "aws_cloudwatch_log_group" "postgresql" {
  name              = "/aws/rds/cluster/${local.name}/postgresql"
  retention_in_days = 14
  kms_key_id        = var.key_arn
}
