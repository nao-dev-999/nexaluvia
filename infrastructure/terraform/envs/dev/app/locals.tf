locals {
  environment = "dev"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
}
