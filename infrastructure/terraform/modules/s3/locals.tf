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

locals {
  buckets = toset(["images", "static", "files", "archive", "oplogs", "logs", "alb-logs", "waf-logs"])
}
