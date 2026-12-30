variable "bucket_prefix" { type = string }
variable "aurora_engine_version" { type = string }
variable "final_snapshot_identifier" { type = string }
variable "cache_user_group_id" { type = string }
module "data" {
  source                    = "../../../modules/data"
  environment               = local.environment
  config                    = module.profile.config
  network                   = data.terraform_remote_state.base.outputs.network
  key_arn                   = data.terraform_remote_state.base.outputs.keys.data
  account_id                = var.account_id
  bucket_prefix             = var.bucket_prefix
  aurora_engine_version     = var.aurora_engine_version
  final_snapshot_identifier = var.final_snapshot_identifier
  cache_user_group_id       = var.cache_user_group_id
  search_role_arns = [for k in ["api", "batch"] : data.terraform_remote_state.base.outputs.task_role_arns[k]]
}
output "endpoints" { value = module.data.endpoints }
output "bucket_names" { value = module.data.bucket_names }
