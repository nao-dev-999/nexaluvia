module "data" {
  archive_order_months      = var.archive_order_months
  db_rotation               = var.db_rotation
  enable_malware_scan       = var.enable_malware_scan
  alert_topic_arn           = var.alert_topic_arn
  providers                 = { aws = aws, aws.osaka = aws.osaka }
  replica_key_arn           = try(data.terraform_remote_state.base.outputs.replica_keys.data, null)
  distribution_arn          = var.distribution_arn
  source                    = "../../_shared/data"
  environment               = local.environment
  config                    = local.config
  network                   = data.terraform_remote_state.base.outputs.network
  key_arn                   = data.terraform_remote_state.base.outputs.keys.data
  account_id                = var.account_id
  bucket_prefix             = var.bucket_prefix
  aurora_engine_version     = var.aurora_engine_version
  final_snapshot_identifier = var.final_snapshot_identifier
  cache_user_group_id       = var.cache_user_group_id
  search_master_user_arn    = var.search_master_user_arn
  search_role_arns          = [for k in ["api", "batch"] : data.terraform_remote_state.base.outputs.task_role_arns[k]]
}
