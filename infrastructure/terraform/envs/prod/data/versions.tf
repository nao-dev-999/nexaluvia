terraform {
  required_version = "= 1.14.3"
  required_providers {
    archive = {
      source  = "hashicorp/archive"
      version = "= 2.7.1"
    }
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.42.0"
    }
  }
  backend "s3" {
    encrypt      = true
    use_lockfile = true
    region       = "ap-northeast-1"
  }
}
