terraform {
  required_version = "= 1.14.3"
  required_providers {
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
