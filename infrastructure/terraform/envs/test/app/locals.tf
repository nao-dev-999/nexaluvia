locals {
  environment = "test"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
}
