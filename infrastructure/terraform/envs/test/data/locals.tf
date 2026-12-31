locals {
  environment = "test"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
  config = {
    db_class            = var.db_class
    db_count            = var.db_count
    backup_days         = var.backup_days
    cache_class         = var.cache_class
    cache_count         = var.cache_count
    search_class        = var.search_class
    search_count        = var.search_count
    deletion_protection = var.deletion_protection
  }
}
