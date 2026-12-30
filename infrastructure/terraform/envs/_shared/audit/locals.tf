locals {
  name       = "ec-${var.environment}-audit"
  trail_arn  = "arn:aws:cloudtrail:ap-northeast-1:${var.account_id}:trail/${local.name}"
  bucket_arn = "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-audit"
}
