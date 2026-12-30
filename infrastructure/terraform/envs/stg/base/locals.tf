locals {
  environment = "stg"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
}
