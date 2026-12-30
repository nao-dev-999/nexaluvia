terraform {
  required_providers {
    aws = {
      source                = "hashicorp/aws"
      configuration_aliases = [aws.osaka]
    }
  }
}
variable "replica_key_arn" {
  type    = string
  default = null
}
locals {
  replicated_buckets = var.environment == "prod" ? toset(["images", "files", "archive", "oplogs"]) : toset([])
}
resource "aws_backup_vault" "tokyo" {
  count       = var.environment == "prod" ? 1 : 0
  name        = local.name
  kms_key_arn = var.key_arn
  lifecycle { prevent_destroy = true }
}
resource "aws_backup_vault" "osaka" {
  provider    = aws.osaka
  count       = var.environment == "prod" ? 1 : 0
  name        = local.name
  kms_key_arn = var.replica_key_arn
  lifecycle { prevent_destroy = true }
}
resource "aws_iam_role" "backup" {
  count = var.environment == "prod" ? 1 : 0
  name  = "${local.name}-backup"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "backup.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy_attachment" "backup" {
  count      = var.environment == "prod" ? 1 : 0
  role       = aws_iam_role.backup[0].name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSBackupServiceRolePolicyForBackup"
}
resource "aws_backup_plan" "main" {
  count = var.environment == "prod" ? 1 : 0
  name  = local.name
  rule {
    rule_name         = "daily-aurora-copy"
    target_vault_name = aws_backup_vault.tokyo[0].name
    schedule          = "cron(0 0 * * ? *)"
    lifecycle { delete_after = 1 }
    copy_action {
      destination_vault_arn = aws_backup_vault.osaka[0].arn
      lifecycle { delete_after = 7 }
    }
  }
}
resource "aws_backup_selection" "aurora" {
  count        = var.environment == "prod" ? 1 : 0
  name         = "aurora"
  plan_id      = aws_backup_plan.main[0].id
  iam_role_arn = aws_iam_role.backup[0].arn
  resources    = [aws_rds_cluster.main.arn]
  depends_on   = [aws_iam_role_policy_attachment.backup]
}
resource "aws_s3_bucket" "replica" {
  provider            = aws.osaka
  for_each            = local.replicated_buckets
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
resource "aws_iam_role" "replication" {
  count = var.environment == "prod" ? 1 : 0
  name  = "${local.name}-s3-replication"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "s3.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "replication" {
  count = var.environment == "prod" ? 1 : 0
  role  = aws_iam_role.replication[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["s3:GetReplicationConfiguration", "s3:ListBucket"], Resource = [for k in local.replicated_buckets : aws_s3_bucket.main[k].arn] },
      { Effect = "Allow", Action = ["s3:GetObjectVersionForReplication", "s3:GetObjectVersionAcl", "s3:GetObjectVersionTagging", "s3:GetObjectRetention", "s3:GetObjectLegalHold"], Resource = [for k in local.replicated_buckets : "${aws_s3_bucket.main[k].arn}/*"] },
      { Effect = "Allow", Action = ["s3:ReplicateObject", "s3:ReplicateTags", "s3:ReplicateDelete"], Resource = [for b in aws_s3_bucket.replica : "${b.arn}/*"] },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.key_arn },
      { Effect = "Allow", Action = ["kms:Encrypt"], Resource = var.replica_key_arn }
    ]
  })
}
resource "aws_s3_bucket_replication_configuration" "main" {
  for_each = local.replicated_buckets
  bucket   = aws_s3_bucket.main[each.key].id
  role     = aws_iam_role.replication[0].arn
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
  depends_on = [aws_s3_bucket_versioning.main, aws_s3_bucket_versioning.replica, aws_s3_bucket_object_lock_configuration.replica, aws_iam_role_policy.replication]
}

resource "aws_s3_bucket_ownership_controls" "replica" {
  provider = aws.osaka
  for_each = aws_s3_bucket.replica
  bucket   = each.value.id
  rule { object_ownership = "BucketOwnerEnforced" }
}
resource "aws_s3_bucket_policy" "replica" {
  provider = aws.osaka
  for_each = aws_s3_bucket.replica
  bucket   = each.value.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat([
      { Effect = "Deny", Principal = "*", Action = "s3:*", Resource = [each.value.arn, "${each.value.arn}/*"], Condition = { Bool = { "aws:SecureTransport" = "false" } } }
      ], [for x in [{
        Effect   = "Deny", Principal = "*", Action = ["s3:GetObject", "s3:GetObjectVersion"],
        Resource = "${each.value.arn}/*", Condition = { StringEquals = { "s3:ExistingObjectTag/GuardDutyMalwareScanStatus" = "THREATS_FOUND" } }
    }] : x if contains(["images", "files"], each.key)])
  })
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
    for_each = each.key == "archive" ? local.archive_order_expirations : {}
    content {
      id     = "orders-${rule.key}"
      status = "Enabled"
      filter { prefix = "orders/${replace(rule.key, "-", "/")}/" }
      expiration { date = rule.value }
    }
  }
  depends_on = [aws_s3_bucket_versioning.replica]
}
