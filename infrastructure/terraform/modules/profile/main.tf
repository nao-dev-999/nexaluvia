variable "environment" {
  type = string
  validation {
    condition     = contains(["dev", "test", "stg", "prod"], var.environment)
    error_message = "Use dev, test, stg or prod."
  }
}
variable "load_test" {
  type    = bool
  default = false
  validation {
    condition     = !var.load_test || var.environment == "stg"
    error_message = "Load-test sizing is allowed only in staging."
  }
}
locals {
  prod_size = var.environment == "prod" || var.load_test
  small     = contains(["dev", "test"], var.environment)
  single    = var.environment == "dev" || (var.environment == "stg" && !var.load_test)
  protected = contains(["prod", "test"], var.environment)
  config    = {
    cidr                = { prod = "10.10.0.0/16", test = "10.20.0.0/16", dev = "10.30.0.0/16", stg = "10.40.0.0/16" }[var.environment]
    nat_count           = local.small ? 1 : 2
    db_class            = local.small ? "db.t4g.medium" : "db.r8g.xlarge"
    db_count            = local.single ? 1 : 2
    backup_days         = { prod = 35, test = 7, dev = 1, stg = 1 }[var.environment]
    cache_class         = local.prod_size ? "cache.t4g.small" : "cache.t4g.micro"
    cache_count         = var.environment == "dev" ? 1 : 2
    search_class        = local.prod_size ? "m7g.large.search" : "t3.small.search"
    search_count        = var.environment == "dev" ? 1 : 2
    deletion_protection = local.protected
    object_lock_days    = { prod = 1826, stg = 1, test = 1, dev = 0 }[var.environment]
    disaster_recovery   = var.environment == "prod"
    task_count          = local.single ? 1 : 2
    www_cpu             = local.small ? 512 : 1024
    api_cpu             = local.small ? 1024 : 2048
    www_max             = local.prod_size ? 6 : (local.single ? 1 : 2)
    api_max             = local.prod_size ? 10 : (local.single ? 1 : 2)
    shutdown            = var.environment != "prod" && !var.load_test
  }
}
output "config" {
  value = local.config
}
