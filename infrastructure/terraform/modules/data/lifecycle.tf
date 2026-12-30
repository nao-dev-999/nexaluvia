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
      synthetics   = { prefix = "synthetics/", days = 31, transition = 0, storage = "" }
      cloudfront   = { prefix = "cloudfront/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      www_access   = { prefix = "www/access/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      admin_access = { prefix = "admin/access/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      api_access   = { prefix = "api/access/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      aurora       = { prefix = "aurora/", days = 365, transition = 90, storage = "DEEP_ARCHIVE" }
      vpc          = { prefix = "vpcflow/", days = 90, transition = 0, storage = "" }
      www_app      = { prefix = "www/app/", days = 90, transition = 0, storage = "" }
      admin_app    = { prefix = "admin/app/", days = 90, transition = 0, storage = "" }
      api_app      = { prefix = "api/app/", days = 90, transition = 0, storage = "" }
      api_db       = { prefix = "api/db/", days = 90, transition = 0, storage = "" }
      api_external = { prefix = "api/external/", days = 90, transition = 0, storage = "" }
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
    for_each = each.key == "archive" ? local.archive_order_expirations : {}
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

variable "archive_order_months" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for m in var.archive_order_months : can(regex("^[0-9]{4}-(0[1-9]|1[0-2])$", m))]) && length(var.archive_order_months) <= 900
    error_message = "Specify actual imported order months as YYYY-MM (up to 900)."
  }
}
locals {
  # Expire after the end of the order month plus ten years.
  archive_order_expirations = { for month in var.archive_order_months : month =>
    format("%04d-%02d-01", tonumber(substr(month, 0, 4)) + 10 + (substr(month, 5, 2) == "12" ? 1 : 0), substr(month, 5, 2) == "12" ? 1 : tonumber(substr(month, 5, 2)) + 1)
  }
}
