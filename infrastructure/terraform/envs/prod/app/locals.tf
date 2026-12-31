locals {
  environment = "prod"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
  config = {
    deletion_protection = var.deletion_protection
    task_count          = var.task_count
    www_cpu             = var.www_cpu
    api_cpu             = var.api_cpu
    www_max             = var.www_max
    api_max             = var.api_max
    shutdown            = var.shutdown
  }
}
