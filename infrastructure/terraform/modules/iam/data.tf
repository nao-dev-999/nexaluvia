data "aws_iam_policy_document" "task_s3" {
  for_each = local.prefix_access
  dynamic "statement" {
    for_each = each.value
    content {
      actions   = statement.value.actions
      resources = [for prefix in statement.value.prefixes : "${var.local_buckets[statement.value.bucket]}/${prefix}*"]
    }
  }
  dynamic "statement" {
    for_each = each.value
    content {
      actions   = ["s3:ListBucket"]
      resources = [var.local_buckets[statement.value.bucket]]
      condition {
        test     = "StringLike"
        variable = "s3:prefix"
        values   = [for prefix in statement.value.prefixes : "${prefix}*"]
      }
    }
  }
  dynamic "statement" {
    for_each = contains(["api", "batch"], each.key) ? [1] : []
    content {
      actions   = ["kms:Decrypt", "kms:GenerateDataKey"]
      resources = [var.key_arn]
      condition {
        test     = "StringEquals"
        variable = "kms:ViaService"
        values   = ["s3.ap-northeast-1.amazonaws.com"]
      }
    }
  }
}
