resource "aws_s3_bucket" "singapore_canary" {
  provider = aws.singapore
  count    = var.local_singapore_enabled ? 1 : 0
  bucket   = "ec-${var.account_id}-prod-sg-canary"
}

resource "aws_s3_bucket_public_access_block" "singapore_canary" {
  provider                = aws.singapore
  count                   = var.local_singapore_enabled ? 1 : 0
  bucket                  = aws_s3_bucket.singapore_canary[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "singapore_canary" {
  provider = aws.singapore
  count    = var.local_singapore_enabled ? 1 : 0
  bucket   = aws_s3_bucket.singapore_canary[0].id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = var.aws_kms_key_singapore_canary[0].arn
    }
  }
}

resource "aws_s3_bucket_policy" "singapore_canary" {
  provider = aws.singapore
  count    = var.local_singapore_enabled ? 1 : 0
  bucket   = aws_s3_bucket.singapore_canary[0].id
  policy = jsonencode({
    Version   = "2012-10-17",
    Statement = [{ Effect = "Deny", Principal = "*", Action = "s3:*", Resource = [aws_s3_bucket.singapore_canary[0].arn, "${aws_s3_bucket.singapore_canary[0].arn}/*"], Condition = { Bool = { "aws:SecureTransport" = "false" } } }]
  })
}

resource "aws_s3_bucket_lifecycle_configuration" "singapore_canary" {
  provider = aws.singapore
  count    = var.local_singapore_enabled ? 1 : 0
  bucket   = aws_s3_bucket.singapore_canary[0].id
  rule {
    id     = "expire"
    status = "Enabled"
    filter {}
    expiration { days = 31 }
    abort_incomplete_multipart_upload { days_after_initiation = 7 }
  }
}

module "access_logs" {
  source             = "../s3-access-logs"
  count              = var.local_singapore_enabled ? 1 : 0
  bucket_name        = "ec-${var.account_id}-prod-app-sg-s3-access"
  account_id         = var.account_id
  source_bucket_arns = [aws_s3_bucket.singapore_canary[0].arn]
  providers          = { aws = aws.singapore }
}

resource "aws_s3_bucket_logging" "singapore_canary" {
  provider      = aws.singapore
  count         = var.local_singapore_enabled ? 1 : 0
  bucket        = aws_s3_bucket.singapore_canary[0].id
  target_bucket = module.access_logs[0].bucket_id
  target_prefix = "s3/singapore_canary/"
}
