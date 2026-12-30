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
