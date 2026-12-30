resource "terraform_data" "ready_aws_synthetics_canary_main" {
  input = [var.ready_aws_iam_role_policy_synthetics, var.ready_aws_route53_record_private]
}

resource "aws_synthetics_canary" "main" {
  for_each                 = var.local_canaries
  name                     = "${var.environment}-${each.key}"
  artifact_s3_location     = "s3://${var.bucket_names["logs"]}/synthetics/${each.key}/"
  execution_role_arn       = var.aws_iam_role_synthetics[each.key].arn
  handler                  = "check.handler"
  runtime_version          = var.synthetics.runtime
  zip_file                 = data.archive_file.synthetics[each.key].output_path
  start_canary             = true
  success_retention_period = 31
  failure_retention_period = 31
  schedule { expression = "rate(${each.value.minutes} ${each.value.minutes == 1 ? "minute" : "minutes"})" }
  run_config {
    timeout_in_seconds = 30
    memory_in_mb       = 960
  }
  dynamic "vpc_config" {
    for_each = each.value.private ? [1] : []
    content {
      subnet_ids         = var.network.subnets.app
      security_group_ids = [var.network.sg_ids.synthetics]
    }
  }
  depends_on = [terraform_data.ready_aws_synthetics_canary_main]
}

resource "terraform_data" "ready_aws_synthetics_canary_singapore" {
  input = [var.ready_aws_iam_role_policy_singapore_canary, var.ready_aws_s3_bucket_public_access_block_singapore_canary, var.ready_aws_s3_bucket_server_side_encryption_configuration_singapore_canary, var.ready_aws_s3_bucket_policy_singapore_canary]
}

resource "aws_synthetics_canary" "singapore" {
  provider                 = aws.singapore
  for_each                 = var.local_singapore_canaries
  name                     = "${var.environment}-${each.key}"
  artifact_s3_location     = "s3://${var.aws_s3_bucket_singapore_canary[0].id}/${each.key}/"
  execution_role_arn       = var.aws_iam_role_singapore_canary[each.key].arn
  handler                  = "check.handler"
  runtime_version          = var.synthetics.runtime
  zip_file                 = data.archive_file.synthetics[each.key].output_path
  start_canary             = true
  success_retention_period = 31
  failure_retention_period = 31
  schedule { expression = "rate(1 minute)" }
  run_config {
    timeout_in_seconds = 30
    memory_in_mb       = 960
  }
  depends_on = [terraform_data.ready_aws_synthetics_canary_singapore]
}
