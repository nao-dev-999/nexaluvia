module "cloudwatch" {
  source     = "../../../modules/cloudwatch-network"
  local_name = local.name
}

module "iam" {
  source                        = "../../../modules/iam-network"
  local_name                    = local.name
  account_id                    = var.account_id
  aws_cloudwatch_log_group_flow = module.cloudwatch.aws_cloudwatch_log_group_flow
}

module "route53" {
  source                      = "../../../modules/route53-network"
  aws_security_group_resolver = module.security_group.aws_security_group_resolver
  aws_subnet_main             = module.vpc.aws_subnet_main
  local_resolver_directions   = local.resolver_directions
  local_name                  = local.name
  vpn                         = var.vpn
  dns_resolver                = var.dns_resolver
  aws_vpc_main                = module.vpc.aws_vpc_main
}

module "security_group" {
  source                    = "../../../modules/security-group"
  aws_vpc_main              = module.vpc.aws_vpc_main
  local_name                = local.name
  sftp_cidrs                = var.sftp_cidrs
  office_cidrs              = var.office_cidrs
  cloudfront_sg_id          = var.cloudfront_sg_id
  local_resolver_directions = local.resolver_directions
  vpn                       = var.vpn
  dns_resolver              = var.dns_resolver
}

module "vpc" {
  source                        = "../../../modules/vpc"
  account_id                    = var.account_id
  local_subnets                 = local.subnets
  bucket_prefix                 = var.bucket_prefix
  environment                   = var.environment
  encryption_monitor            = var.encryption_monitor
  aws_cloudwatch_log_group_flow = module.cloudwatch.aws_cloudwatch_log_group_flow
  aws_iam_role_flow             = module.iam.aws_iam_role_flow
  local_name                    = local.name
  cidr                          = var.cidr
  nat_count                     = var.nat_count
}

module "vpn" {
  source               = "../../../modules/vpn"
  local_name           = local.name
  vpn                  = var.vpn
  aws_vpc_main         = module.vpc.aws_vpc_main
  aws_route_table_main = module.vpc.aws_route_table_main
  local_subnets        = local.subnets
}
