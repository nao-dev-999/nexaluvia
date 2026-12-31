terraform {
  required_version = "= 1.14.3"
  required_providers {
    aws = {
      source                = "hashicorp/aws"
      version               = "= 6.42.0"
      configuration_aliases = [aws.global, aws.singapore]
    }
  }
}
