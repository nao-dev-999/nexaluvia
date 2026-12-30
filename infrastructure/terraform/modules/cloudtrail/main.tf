resource "terraform_data" "ready_aws_cloudtrail_audit" {
  input = [var.ready_aws_s3_bucket_policy_audit, var.ready_aws_s3_bucket_server_side_encryption_configuration_audit, var.ready_aws_s3_bucket_ownership_controls_audit]
}

resource "aws_cloudtrail" "audit" {
  name                          = var.local_name
  s3_bucket_name                = var.aws_s3_bucket_audit.id
  kms_key_id                    = var.aws_kms_key_audit.arn
  include_global_service_events = true
  is_multi_region_trail         = true
  enable_log_file_validation    = true
  enable_logging                = true
  event_selector {
    read_write_type           = "All"
    include_management_events = true
    data_resource {
      type   = "AWS::S3::Object"
      values = flatten([for env in(var.environment == "prod" ? ["prod"] : ["dev", "test", "stg"]) : [for bucket in ["files", "archive", "oplogs"] : "arn:aws:s3:::${var.bucket_prefix}-${env}-${bucket}/"]])
    }
    data_resource {
      type   = "AWS::Lambda::Function"
      values = flatten([for env in(var.environment == "prod" ? ["prod"] : ["dev", "test", "stg"]) : [for function in ["operator-control", "screen-maintenance"] : "arn:aws:lambda:ap-northeast-1:${var.account_id}:function:ec-${env}-${function}"]])
    }
  }
  depends_on = [terraform_data.ready_aws_cloudtrail_audit]
}
