resource "aws_config_configuration_recorder" "main" {
  name     = var.local_name
  role_arn = var.aws_iam_role_config.arn
  recording_group {
    all_supported                 = true
    include_global_resource_types = true
  }
}

resource "terraform_data" "ready_aws_config_delivery_channel_main" {
  input = [var.ready_aws_iam_role_policy_delivery, var.ready_aws_s3_bucket_policy_audit]
}

resource "aws_config_delivery_channel" "main" {
  name           = var.local_name
  s3_bucket_name = var.aws_s3_bucket_audit.id
  s3_kms_key_arn = var.aws_kms_key_audit.arn
  depends_on     = [aws_config_configuration_recorder.main, terraform_data.ready_aws_config_delivery_channel_main]
}

resource "terraform_data" "ready_aws_config_configuration_recorder_status_main" {
  input = [var.ready_aws_iam_role_policy_attachment_config]
}

resource "aws_config_configuration_recorder_status" "main" {
  name       = aws_config_configuration_recorder.main.name
  is_enabled = true
  depends_on = [aws_config_delivery_channel.main, terraform_data.ready_aws_config_configuration_recorder_status_main]
}

resource "aws_config_config_rule" "baseline" {
  for_each = toset(["S3_BUCKET_PUBLIC_READ_PROHIBITED", "S3_BUCKET_PUBLIC_WRITE_PROHIBITED", "S3_BUCKET_SERVER_SIDE_ENCRYPTION_ENABLED", "RESTRICTED_INCOMING_TRAFFIC", "RDS_STORAGE_ENCRYPTED"])
  name     = "${var.local_name}-${lower(replace(each.key, "_", "-"))}"
  source {
    owner             = "AWS"
    source_identifier = each.key
  }
  depends_on = [aws_config_configuration_recorder_status.main]
}
