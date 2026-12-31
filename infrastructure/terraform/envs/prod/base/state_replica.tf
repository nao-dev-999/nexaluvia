resource "aws_s3_bucket" "state_replica" {
  provider = aws.osaka
  count    = var.enable_state_replication ? 1 : 0
  bucket   = "${var.state_bucket}-osaka"
  lifecycle { prevent_destroy = true }
}

resource "aws_s3_bucket_public_access_block" "state_replica" {
  provider                = aws.osaka
  count                   = var.enable_state_replication ? 1 : 0
  bucket                  = aws_s3_bucket.state_replica[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "state_replica" {
  provider = aws.osaka
  count    = var.enable_state_replication ? 1 : 0
  bucket   = aws_s3_bucket.state_replica[0].id
  rule { object_ownership = "BucketOwnerEnforced" }
}

resource "aws_s3_bucket_versioning" "state_replica" {
  provider = aws.osaka
  count    = var.enable_state_replication ? 1 : 0
  bucket   = aws_s3_bucket.state_replica[0].id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "state_replica" {
  provider = aws.osaka
  count    = var.enable_state_replication ? 1 : 0
  bucket   = aws_s3_bucket.state_replica[0].id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = module.keys.replica_keys.data
    }
  }
}

resource "aws_s3_bucket_policy" "state_replica" {
  provider = aws.osaka
  count    = var.enable_state_replication ? 1 : 0
  bucket   = aws_s3_bucket.state_replica[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Deny", Principal = "*", Action = "s3:*", Resource = [aws_s3_bucket.state_replica[0].arn, "${aws_s3_bucket.state_replica[0].arn}/*"], Condition = { Bool = { "aws:SecureTransport" = "false" } } }]
  })
}

resource "aws_s3_bucket_lifecycle_configuration" "state_replica" {
  provider = aws.osaka
  count    = var.enable_state_replication ? 1 : 0
  bucket   = aws_s3_bucket.state_replica[0].id
  rule {
    id     = "noncurrent"
    status = "Enabled"
    filter {}
    noncurrent_version_expiration { noncurrent_days = 365 }
  }
  depends_on = [aws_s3_bucket_versioning.state_replica]
}

resource "aws_iam_role" "state_replica" {
  count = var.enable_state_replication ? 1 : 0
  name  = "ec-prod-state-replication"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "s3.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "state_replica" {
  count = var.enable_state_replication ? 1 : 0
  role  = aws_iam_role.state_replica[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["s3:GetReplicationConfiguration", "s3:ListBucket"], Resource = "arn:aws:s3:::${var.state_bucket}" },
      { Effect = "Allow", Action = ["s3:GetObjectVersionForReplication", "s3:GetObjectVersionAcl", "s3:GetObjectVersionTagging"], Resource = "arn:aws:s3:::${var.state_bucket}/prod/*/terraform.tfstate*" },
      { Effect = "Allow", Action = ["s3:ReplicateObject", "s3:ReplicateTags", "s3:ReplicateDelete"], Resource = "${aws_s3_bucket.state_replica[0].arn}/prod/*/terraform.tfstate*" },
      { Effect = "Allow", Action = "kms:Decrypt", Resource = module.keys.keys.data },
      { Effect = "Allow", Action = ["kms:Encrypt", "kms:GenerateDataKey"], Resource = module.keys.replica_keys.data }
    ]
  })
}

resource "aws_s3_bucket_replication_configuration" "state" {
  count  = var.enable_state_replication ? 1 : 0
  bucket = var.state_bucket
  role   = aws_iam_role.state_replica[0].arn
  dynamic "rule" {
    for_each = { base = 1, data = 2, app = 3 }
    content {
      id       = "prod-${rule.key}-state"
      status   = "Enabled"
      priority = rule.value
      # Copy state and its lock-file prefix; replica is never an active backend.
      filter { prefix = "prod/${rule.key}/terraform.tfstate" }
      delete_marker_replication { status = "Enabled" }
      source_selection_criteria {
        sse_kms_encrypted_objects { status = "Enabled" }
      }
      destination {
        bucket = aws_s3_bucket.state_replica[0].arn
        encryption_configuration { replica_kms_key_id = module.keys.replica_keys.data }
      }
    }
  }
  depends_on = [aws_iam_role_policy.state_replica, aws_s3_bucket_versioning.state_replica, aws_s3_bucket_server_side_encryption_configuration.state_replica]
}

module "state_access_logs" {
  source             = "../../../modules/s3-access-logs"
  count              = var.enable_state_replication ? 1 : 0
  bucket_name        = "ec-${var.account_id}-prod-state-osaka-s3-access"
  account_id         = var.account_id
  source_bucket_arns = [aws_s3_bucket.state_replica[0].arn]
  providers          = { aws = aws.osaka }
}

resource "aws_s3_bucket_logging" "state_replica" {
  provider      = aws.osaka
  count         = var.enable_state_replication ? 1 : 0
  bucket        = aws_s3_bucket.state_replica[0].id
  target_bucket = module.state_access_logs[0].bucket_id
  target_prefix = "s3/state-replica/"
}
