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
    for_each = each.key == "alb-logs" ? [30] : (each.key == "waf-logs" ? [365] : [])
    content {
      id     = "log-retention"
      status = "Enabled"
      filter {}
      expiration { days = rule.value }
    }
  }
  depends_on = [aws_s3_bucket_versioning.main]
}
