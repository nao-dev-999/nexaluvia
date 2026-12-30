data "terraform_remote_state" "base" {
  backend = "s3"
  config  = {
    bucket  = var.state_bucket
    key     = "test/base/terraform.tfstate"
    region  = "ap-northeast-1"
    encrypt = true
  }
}

data "terraform_remote_state" "data" {
  backend = "s3"
  config  = {
    bucket  = var.state_bucket
    key     = "test/data/terraform.tfstate"
    region  = "ap-northeast-1"
    encrypt = true
  }
}
