variable "account_id" {
  type = string
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "AWS account ID must be 12 digits."
  }
}
variable "load_test" {
  type    = bool
  default = false
}
variable "state_bucket" {
  type = string
}
locals {
  environment = "prod"
  tags        = { Env = local.environment, System = "ec", ManagedBy = "terraform" }
}
provider "aws" {
  region              = "ap-northeast-1"
  allowed_account_ids = [var.account_id]
  default_tags {
    tags = local.tags
  }
}
provider "aws" {
  alias               = "global"
  region              = "us-east-1"
  allowed_account_ids = [var.account_id]
  default_tags {
    tags = local.tags
  }
}
provider "aws" {
  alias               = "osaka"
  region              = "ap-northeast-3"
  allowed_account_ids = [var.account_id]
  default_tags {
    tags = local.tags
  }
}
module "profile" {
  source      = "../../../modules/profile"
  environment = local.environment
  load_test   = var.load_test
}

provider "aws" {
  alias               = "singapore"
  region              = "ap-southeast-1"
  allowed_account_ids = [var.account_id]
  default_tags { tags = local.tags }
}
