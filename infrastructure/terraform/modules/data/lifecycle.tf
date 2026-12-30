locals {
  retention_rules = {
    files = {
      inbound    = { prefix = "inbound/", days = 90, transition = 0, storage = "" }
      work       = { prefix = "work/", days = 90, transition = 0, storage = "" }
      outbound   = { prefix = "outbound/", days = 90, transition = 0, storage = "" }
      stock      = { prefix = "report/stock_diff/", days = 365, transition = 30, storage = "STANDARD_IA" }
      settlement = { prefix = "report/settlement_diff/", days = 1826, transition = 30, storage = "STANDARD_IA" }
      products   = { prefix = "import/products/", days = 30, transition = 0, storage = "" }
      prices     = { prefix = "import/prices/", days = 30, transition = 0, storage = "" }
    }
    archive = {
      orders  = { prefix = "orders/", days = 0, transition = 30, storage = "DEEP_ARCHIVE" }
      reviews = { prefix = "reviews/", days = 0, transition = 30, storage = "DEEP_ARCHIVE" }
    }
    oplogs = {
      operation = { prefix = "operation/", days = 1826, transition = 365, storage = "DEEP_ARCHIVE" }
    }
    logs = {
      cloudfront   = { prefix = "cloudfront/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      www_access   = { prefix = "www/access/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      admin_access = { prefix = "admin/access/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      api_access   = { prefix = "api/access/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      aurora       = { prefix = "aurora/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      vpc          = { prefix = "vpcflow/", days = 90, transition = 0, storage = "" }
      batch        = { prefix = "batch/", days = 90, transition = 0, storage = "" }
    }
  }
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
