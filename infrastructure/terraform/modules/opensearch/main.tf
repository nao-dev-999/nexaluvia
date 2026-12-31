resource "aws_opensearch_domain" "main" {
  domain_name    = var.local_name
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
  advanced_security_options {
    enabled                        = true
    internal_user_database_enabled = false
    master_user_options {
      master_user_arn = var.search_master_user_arn
    }
  }
  log_publishing_options {
    cloudwatch_log_group_arn = var.search_audit_log_arn
    log_type                 = "AUDIT_LOGS"
    enabled                  = true
  }
  access_policies = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { AWS = sort(tolist(setunion(var.search_role_arns, toset([var.search_master_user_arn])))) }
      Action    = "es:ESHttp*"
      Resource  = "arn:aws:es:ap-northeast-1:${var.account_id}:domain/${var.local_name}/*"
    }]
  })
  lifecycle {
    prevent_destroy = true
    precondition {
      condition     = startswith(var.search_master_user_arn, "arn:aws:iam::${var.account_id}:role/") && !contains(var.search_role_arns, var.search_master_user_arn)
      error_message = "Specify a dedicated OpenSearch administrator IAM role in this account, not an application task role."
    }
  }
}
