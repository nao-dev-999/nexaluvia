locals {
  environment = "prod"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
}
