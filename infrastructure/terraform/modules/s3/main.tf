resource "aws_s3_bucket" "replica" {
  provider            = aws.osaka
  for_each            = var.local_replicated_buckets
  bucket              = "${var.bucket_prefix}-${var.environment}-${each.key}-osaka"
  object_lock_enabled = each.key == "oplogs"
  lifecycle { prevent_destroy = true }
}

resource "aws_s3_bucket_public_access_block" "replica" {
  provider                = aws.osaka
  for_each                = aws_s3_bucket.replica
  bucket                  = each.value.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_versioning" "replica" {
  provider = aws.osaka
  for_each = aws_s3_bucket.replica
  bucket   = each.value.id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "replica" {
  provider = aws.osaka
  for_each = aws_s3_bucket.replica
  bucket   = each.value.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = each.key == "images" ? "AES256" : "aws:kms"
      kms_master_key_id = each.key == "images" ? null : var.replica_key_arn
    }
  }
}

resource "aws_s3_bucket_object_lock_configuration" "replica" {
  provider = aws.osaka
  count    = var.environment == "prod" ? 1 : 0
  bucket   = aws_s3_bucket.replica["oplogs"].id
  rule {
    default_retention {
      mode  = "COMPLIANCE"
      years = 5
    }
  }
  depends_on = [aws_s3_bucket_versioning.replica]
}

resource "terraform_data" "ready_aws_s3_bucket_replication_configuration_main" {
  input = [var.ready_aws_iam_role_policy_replication]
}

resource "aws_s3_bucket_replication_configuration" "main" {
  for_each = var.local_replicated_buckets
  bucket   = aws_s3_bucket.main[each.key].id
  role     = var.aws_iam_role_replication[0].arn
  rule {
    id       = "osaka"
    status   = "Enabled"
    priority = 1
    filter {}
    delete_marker_replication { status = each.key == "oplogs" ? "Disabled" : "Enabled" }
    dynamic "source_selection_criteria" {
      for_each = each.key == "images" ? [] : [1]
      content {
        sse_kms_encrypted_objects { status = "Enabled" }
      }
    }
    destination {
      bucket = aws_s3_bucket.replica[each.key].arn
      dynamic "encryption_configuration" {
        for_each = each.key == "images" ? [] : [1]
        content { replica_kms_key_id = var.replica_key_arn }
      }
    }
  }
  depends_on = [aws_s3_bucket_versioning.main, aws_s3_bucket_versioning.replica, aws_s3_bucket_object_lock_configuration.replica, terraform_data.ready_aws_s3_bucket_replication_configuration_main]
}

resource "aws_s3_bucket_ownership_controls" "replica" {
  provider = aws.osaka
  for_each = aws_s3_bucket.replica
  bucket   = each.value.id
  rule { object_ownership = "BucketOwnerEnforced" }
}

resource "aws_s3_bucket_policy" "replica" {
  provider   = aws.osaka
  for_each   = aws_s3_bucket.replica
  bucket     = aws_s3_bucket.replica[each.key].id
  policy     = data.aws_iam_policy_document.replica[each.key].json
  depends_on = [aws_s3_bucket_public_access_block.replica]
}

resource "aws_s3_bucket_lifecycle_configuration" "replica" {
  provider = aws.osaka
  for_each = aws_s3_bucket.replica
  bucket   = each.value.id
  rule {
    id     = "abort-multipart"
    status = "Enabled"
    filter {}
    abort_incomplete_multipart_upload { days_after_initiation = 7 }
  }
  dynamic "rule" {
    for_each = each.key == "oplogs" ? [] : [1]
    content {
      id     = "noncurrent-versions"
      status = "Enabled"
      filter {}
      noncurrent_version_expiration { noncurrent_days = 90 }
    }
  }
  dynamic "rule" {
    for_each = try(local.retention_rules[each.key], {})
    content {
      id     = rule.key
      status = "Enabled"
      filter { prefix = rule.value.prefix }
      dynamic "expiration" {
        for_each = rule.value.days > 0 ? [rule.value.days] : []
        content { days = expiration.value }
      }
      dynamic "transition" {
        for_each = rule.value.transition > 0 ? [rule.value.transition] : []
        content {
          days          = transition.value
          storage_class = rule.value.storage
        }
      }
    }
  }
  dynamic "rule" {
    for_each = each.key == "archive" ? var.local_archive_order_expirations : {}
    content {
      id     = "orders-${rule.key}"
      status = "Enabled"
      filter { prefix = "orders/${replace(rule.key, "-", "/")}/" }
      expiration { date = rule.value }
    }
  }
  depends_on = [aws_s3_bucket_versioning.replica]
}

resource "aws_s3_bucket_lifecycle_configuration" "main" {
  for_each = aws_s3_bucket.main
  bucket   = each.value.id
  rule {
    id     = "abort-multipart"
    status = "Enabled"
    filter {}
    abort_incomplete_multipart_upload { days_after_initiation = 7 }
  }
  dynamic "rule" {
    for_each = contains(["images", "files", "archive"], each.key) ? [1] : []
    content {
      id     = "noncurrent-versions"
      status = "Enabled"
      filter {}
      noncurrent_version_expiration { noncurrent_days = 90 }
    }
  }
  dynamic "rule" {
    for_each = each.key == "oplogs" ? [1] : []
    content {
      id     = "operation-noncurrent"
      status = "Enabled"
      filter { prefix = "operation/" }
      noncurrent_version_transition {
        noncurrent_days = 365
        storage_class   = "DEEP_ARCHIVE"
      }
      noncurrent_version_expiration { noncurrent_days = 1826 }
    }
  }
  dynamic "rule" {
    for_each = each.key == "alb-logs" ? [30] : (each.key == "waf-logs" ? [365] : [])
    content {
      id     = "log-retention"
      status = "Enabled"
      filter {}
      expiration { days = rule.value }
    }
  }
  dynamic "rule" {
    for_each = try(local.retention_rules[each.key], {})
    content {
      id     = rule.key
      status = "Enabled"
      filter { prefix = rule.value.prefix }
      dynamic "expiration" {
        for_each = rule.value.days > 0 ? [rule.value.days] : []
        content { days = expiration.value }
      }
      dynamic "transition" {
        for_each = rule.value.transition > 0 ? [rule.value.transition] : []
        content {
          days          = transition.value
          storage_class = rule.value.storage
        }
      }
    }
  }
  dynamic "rule" {
    for_each = each.key == "archive" ? var.local_archive_order_expirations : {}
    content {
      id     = "orders-${rule.key}"
      status = "Enabled"
      filter { prefix = "orders/${replace(rule.key, "-", "/")}/" }
      expiration { date = rule.value }
    }
  }
  dynamic "rule" {
    for_each = each.key == "waf-logs" ? [1] : []
    content {
      id     = "waf-archive"
      status = "Enabled"
      filter {}
      transition {
        days          = 90
        storage_class = "DEEP_ARCHIVE"
      }
    }
  }
  dynamic "rule" {
    # The release workflow may ONLY tag an asset after the seven-day rollback window.
    for_each = each.key == "static" ? [1] : []
    content {
      id     = "retired-static"
      status = "Enabled"
      filter {
        and {
          prefix = "www/_next/static/"
          tags   = { retired = "true" }
        }
      }
      expiration { days = 7 }
    }
  }
  depends_on = [aws_s3_bucket_versioning.main]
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

resource "aws_s3_bucket_policy" "main" {
  for_each   = aws_s3_bucket.main
  bucket     = aws_s3_bucket.main[each.key].id
  policy     = data.aws_iam_policy_document.bucket[each.key].json
  depends_on = [aws_s3_bucket_public_access_block.main]
}

module "access_logs" {
  source             = "../s3-access-logs"
  bucket_name        = "ec-${var.account_id}-${var.environment}-data-tokyo-s3-access"
  account_id         = var.account_id
  source_bucket_arns = [for bucket in aws_s3_bucket.main : bucket.arn]
}

module "replica_access_logs" {
  source             = "../s3-access-logs"
  count              = length(var.local_replicated_buckets) > 0 ? 1 : 0
  bucket_name        = "ec-${var.account_id}-${var.environment}-data-osaka-s3-access"
  account_id         = var.account_id
  source_bucket_arns = [for bucket in aws_s3_bucket.replica : bucket.arn]
  providers          = { aws = aws.osaka }
}

resource "aws_s3_bucket_logging" "main" {
  for_each      = aws_s3_bucket.main
  bucket        = aws_s3_bucket.main[each.key].id
  target_bucket = module.access_logs.bucket_id
  target_prefix = "s3/${each.key}/"
}

resource "aws_s3_bucket_logging" "replica" {
  provider      = aws.osaka
  for_each      = aws_s3_bucket.replica
  bucket        = aws_s3_bucket.replica[each.key].id
  target_bucket = module.replica_access_logs[0].bucket_id
  target_prefix = "s3/${each.key}/"
}
