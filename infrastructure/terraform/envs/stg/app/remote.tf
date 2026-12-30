data "terraform_remote_state" "base" {
  backend = "s3"
  config  = {
    bucket  = var.state_bucket
    key     = "stg/base/terraform.tfstate"
    region  = "ap-northeast-1"
    encrypt = true
  }
}

data "terraform_remote_state" "data" {
  backend = "s3"
  config  = {
    bucket  = var.state_bucket
    key     = "stg/data/terraform.tfstate"
    region  = "ap-northeast-1"
    encrypt = true
  }
}
