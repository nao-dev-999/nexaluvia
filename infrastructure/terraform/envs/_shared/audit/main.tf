module "cloudtrail" {
  source                                                         = "../../../modules/cloudtrail"
  ready_aws_s3_bucket_policy_audit                               = module.s3.ready_aws_s3_bucket_policy_audit
  ready_aws_s3_bucket_server_side_encryption_configuration_audit = module.s3.ready_aws_s3_bucket_server_side_encryption_configuration_audit
  ready_aws_s3_bucket_ownership_controls_audit                   = module.s3.ready_aws_s3_bucket_ownership_controls_audit
  aws_s3_bucket_audit                                            = module.s3.aws_s3_bucket_audit
  aws_kms_key_audit                                              = module.kms.aws_kms_key_audit
  local_name                                                     = local.name
  bucket_prefix                                                  = var.bucket_prefix
  account_id                                                     = var.account_id
  environment                                                    = var.environment
}

module "config" {
  source                                      = "../../../modules/config"
  aws_iam_role_config                         = module.iam.aws_iam_role_config
  local_name                                  = local.name
  ready_aws_iam_role_policy_delivery          = module.iam.ready_aws_iam_role_policy_delivery
  ready_aws_s3_bucket_policy_audit            = module.s3.ready_aws_s3_bucket_policy_audit
  aws_s3_bucket_audit                         = module.s3.aws_s3_bucket_audit
  aws_kms_key_audit                           = module.kms.aws_kms_key_audit
  ready_aws_iam_role_policy_attachment_config = module.iam.ready_aws_iam_role_policy_attachment_config
}

module "guardduty" {
  source = "../../../modules/guardduty"
}

module "iam" {
  source            = "../../../modules/iam-audit"
  local_name        = local.name
  account_id        = var.account_id
  aws_kms_key_audit = module.kms.aws_kms_key_audit
  local_bucket_arn  = local.bucket_arn
}

module "kms" {
  source          = "../../../modules/kms-audit"
  local_name      = local.name
  local_trail_arn = local.trail_arn
  account_id      = var.account_id
}

module "s3" {
  source            = "../../../modules/s3-audit"
  bucket_prefix     = var.bucket_prefix
  environment       = var.environment
  aws_kms_key_audit = module.kms.aws_kms_key_audit
  local_bucket_arn  = local.bucket_arn
  local_trail_arn   = local.trail_arn
  account_id        = var.account_id
}
