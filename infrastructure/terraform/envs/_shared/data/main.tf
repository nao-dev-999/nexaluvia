module "backup" {
  source                                      = "../../../modules/backup"
  local_name                                  = local.name
  key_arn                                     = var.key_arn
  environment                                 = var.environment
  replica_key_arn                             = var.replica_key_arn
  ready_aws_iam_role_policy_attachment_backup = module.iam.ready_aws_iam_role_policy_attachment_backup
  aws_iam_role_backup                         = module.iam.aws_iam_role_backup
  aws_rds_cluster_main                        = module.rds.aws_rds_cluster_main
  providers                                   = { aws = aws, aws.osaka = aws.osaka }
}

module "cloudwatch" {
  source                 = "../../../modules/cloudwatch-data"
  account_id             = var.account_id
  local_name             = local.name
  key_arn                = var.key_arn
  local_data_alarm_specs = local.data_alarm_specs
  alert_topic_arn        = var.alert_topic_arn
  environment            = var.environment
  db_rotation            = var.db_rotation
}

module "elasticache" {
  source              = "../../../modules/elasticache"
  local_name          = local.name
  network             = var.network
  key_arn             = var.key_arn
  config              = var.config
  cache_user_group_id = var.cache_user_group_id
}

module "guardduty" {
  source                            = "../../../modules/guardduty-data"
  ready_aws_iam_role_policy_malware = module.iam.ready_aws_iam_role_policy_malware
  ready_aws_s3_bucket_policy_main   = module.s3.ready_aws_s3_bucket_policy_main
  aws_iam_role_malware              = module.iam.aws_iam_role_malware
  aws_s3_bucket_main                = module.s3.aws_s3_bucket_main
  local_malware_buckets             = local.malware_buckets
}

module "iam" {
  source                            = "../../../modules/iam-data"
  local_name                        = local.name
  environment                       = var.environment
  aws_s3_bucket_main                = module.s3.aws_s3_bucket_main
  aws_s3_bucket_replica             = module.s3.aws_s3_bucket_replica
  local_replicated_buckets          = local.replicated_buckets
  key_arn                           = var.key_arn
  replica_key_arn                   = var.replica_key_arn
  local_malware_buckets             = local.malware_buckets
  local_malware_rule_arn            = local.malware_rule_arn
  account_id                        = var.account_id
  db_rotation                       = var.db_rotation
  aws_cloudwatch_log_group_rotation = module.cloudwatch.aws_cloudwatch_log_group_rotation
}

module "lambda" {
  source                             = "../../../modules/lambda-data"
  db_rotation                        = var.db_rotation
  ready_aws_iam_role_policy_rotation = module.iam.ready_aws_iam_role_policy_rotation
  aws_iam_role_rotation              = module.iam.aws_iam_role_rotation
  aws_rds_cluster_main               = module.rds.aws_rds_cluster_main
  local_name                         = local.name
  account_id                         = var.account_id
  network                            = var.network
  environment                        = var.environment
}

module "opensearch" {
  source                 = "../../../modules/opensearch"
  local_name             = local.name
  key_arn                = var.key_arn
  config                 = var.config
  search_role_arns       = var.search_role_arns
  search_master_user_arn = var.search_master_user_arn
  search_audit_log_arn   = module.cloudwatch.search_audit_log_arn
  account_id             = var.account_id
  network                = var.network
}

module "rds" {
  source                                    = "../../../modules/rds"
  local_name                                = local.name
  network                                   = var.network
  ready_aws_cloudwatch_log_group_postgresql = module.cloudwatch.ready_aws_cloudwatch_log_group_postgresql
  final_snapshot_identifier                 = var.final_snapshot_identifier
  key_arn                                   = var.key_arn
  config                                    = var.config
  aurora_engine_version                     = var.aurora_engine_version
  aws_iam_role_rds_monitor                  = module.iam.aws_iam_role_rds_monitor
}

module "s3" {
  source                                = "../../../modules/s3"
  local_replicated_buckets              = local.replicated_buckets
  bucket_prefix                         = var.bucket_prefix
  environment                           = var.environment
  replica_key_arn                       = var.replica_key_arn
  ready_aws_iam_role_policy_replication = module.iam.ready_aws_iam_role_policy_replication
  aws_iam_role_replication              = module.iam.aws_iam_role_replication
  local_archive_order_expirations       = local.archive_order_expirations
  key_arn                               = var.key_arn
  account_id                            = var.account_id
  aws_iam_role_malware                  = module.iam.aws_iam_role_malware
  local_malware_buckets                 = local.malware_buckets
  local_name                            = local.name
  distribution_arn                      = var.distribution_arn
  providers                             = { aws = aws, aws.osaka = aws.osaka }
}

module "secretsmanager" {
  source                               = "../../../modules/secretsmanager-data"
  ready_aws_lambda_permission_rotation = module.lambda.ready_aws_lambda_permission_rotation
  aws_lambda_function_rotation         = module.lambda.aws_lambda_function_rotation
  db_rotation                          = var.db_rotation
}
