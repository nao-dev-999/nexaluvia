resource "terraform_data" "ready_aws_guardduty_malware_protection_plan_main" {
  input = [var.ready_aws_iam_role_policy_malware, var.ready_aws_s3_bucket_policy_main]
}

resource "aws_guardduty_malware_protection_plan" "main" {
  for_each = var.local_malware_buckets
  role     = var.aws_iam_role_malware[each.key].arn
  protected_resource {
    s3_bucket {
      bucket_name     = var.aws_s3_bucket_main[each.key].id
      object_prefixes = each.value
    }
  }
  actions {
    tagging { status = "ENABLED" }
  }
  depends_on = [terraform_data.ready_aws_guardduty_malware_protection_plan_main]
}
