variable "distribution_arn" {
  type    = string
  default = null
  validation {
    condition     = var.distribution_arn == null || can(regex("^arn:aws:cloudfront::[0-9]{12}:distribution/[A-Z0-9]+$", var.distribution_arn))
    error_message = "Provide the exact CloudFront distribution ARN after the app state is created."
  }
}
data "aws_iam_policy_document" "bucket" {
  for_each = aws_s3_bucket.main
  statement {
    sid       = "DenyInsecureTransport"
    effect    = "Deny"
    actions   = ["s3:*"]
    resources = [each.value.arn, "${each.value.arn}/*"]
    principals {
      type        = "*"
      identifiers = ["*"]
    }
    condition {
      test     = "Bool"
      variable = "aws:SecureTransport"
      values   = ["false"]
    }
  }
  dynamic "statement" {
    for_each = contains(["images", "files"], each.key) ? [1] : []
    content {
      sid       = "DenyMalware"
      effect    = "Deny"
      actions   = ["s3:GetObject", "s3:GetObjectVersion"]
      resources = ["${each.value.arn}/*"]
      principals {
        type        = "*"
        identifiers = ["*"]
      }
      condition {
        test     = "StringEquals"
        variable = "s3:ExistingObjectTag/GuardDutyMalwareScanStatus"
        values   = ["THREATS_FOUND"]
      }
    }
  }
  dynamic "statement" {
    for_each = contains(keys(local.malware_buckets), each.key) ? [1] : []
    content {
      sid       = "DenyUnscannedObject"
      effect    = "Deny"
      actions   = ["s3:GetObject", "s3:GetObjectVersion"]
      resources = [for p in local.malware_buckets[each.key] : "${each.value.arn}/${p}*"]
      principals {
        type        = "*"
        identifiers = ["*"]
      }
      condition {
        test     = "StringNotEquals"
        variable = "s3:ExistingObjectTag/GuardDutyMalwareScanStatus"
        values   = ["NO_THREATS_FOUND"]
      }
      condition {
        test     = "ArnNotEquals"
        variable = "aws:PrincipalArn"
        values   = [aws_iam_role.malware[each.key].arn]
      }
    }
  }
  dynamic "statement" {
    for_each = contains(keys(local.malware_buckets), each.key) ? [1] : []
    content {
      sid       = "DenyForgedScanTag"
      effect    = "Deny"
      actions   = ["s3:PutObject", "s3:PutObjectTagging", "s3:PutObjectVersionTagging"]
      resources = [for p in local.malware_buckets[each.key] : "${each.value.arn}/${p}*"]
      principals {
        type        = "*"
        identifiers = ["*"]
      }
      condition {
        test     = "ForAnyValue:StringEquals"
        variable = "s3:RequestObjectTagKeys"
        values   = ["GuardDutyMalwareScanStatus"]
      }
      condition {
        test     = "ArnNotEquals"
        variable = "aws:PrincipalArn"
        values   = [aws_iam_role.malware[each.key].arn]
      }
    }
  }
  dynamic "statement" {
    for_each = contains(["images", "static"], each.key) && var.distribution_arn != null ? [1] : []
    content {
      sid       = "CloudFrontOAC"
      actions   = ["s3:GetObject"]
      resources = [each.key == "static" ? "${each.value.arn}/www/*" : "${each.value.arn}/*"]
      principals {
        type        = "Service"
        identifiers = ["cloudfront.amazonaws.com"]
      }
      condition {
        test     = "StringEquals"
        variable = "AWS:SourceArn"
        values   = [var.distribution_arn]
      }
    }
  }
  dynamic "statement" {
    for_each = contains(["logs", "waf-logs"], each.key) ? [1] : []
    content {
      sid       = "AWSLogDeliveryWrite"
      actions   = ["s3:PutObject"]
      resources = [each.key == "logs" ? "${each.value.arn}/cloudfront/*" : "${each.value.arn}/AWSLogs/${var.account_id}/*"]
      principals {
        type        = "Service"
        identifiers = ["delivery.logs.amazonaws.com"]
      }
      condition {
        test     = "StringEquals"
        variable = "aws:SourceAccount"
        values   = [var.account_id]
      }
      condition {
        test     = "StringEquals"
        variable = "s3:x-amz-acl"
        values   = ["bucket-owner-full-control"]
      }
      condition {
        test     = "ArnLike"
        variable = "aws:SourceArn"
        values   = ["arn:aws:logs:us-east-1:${var.account_id}:*"]
      }
    }
  }
  dynamic "statement" {
    for_each = contains(["logs", "waf-logs"], each.key) ? [1] : []
    content {
      sid       = "AWSLogDeliveryAclCheck"
      actions   = ["s3:GetBucketAcl", "s3:ListBucket"]
      resources = [each.value.arn]
      principals {
        type        = "Service"
        identifiers = ["delivery.logs.amazonaws.com"]
      }
      condition {
        test     = "StringEquals"
        variable = "aws:SourceAccount"
        values   = [var.account_id]
      }
      condition {
        test     = "ArnLike"
        variable = "aws:SourceArn"
        values   = ["arn:aws:logs:us-east-1:${var.account_id}:*"]
      }
    }
  }
  dynamic "statement" {
    for_each = each.key == "alb-logs" ? [1] : []
    content {
      sid       = "ALBLogDelivery"
      actions   = ["s3:PutObject"]
      resources = ["${each.value.arn}/AWSLogs/${var.account_id}/*"]
      principals {
        type        = "Service"
        identifiers = ["logdelivery.elasticloadbalancing.amazonaws.com"]
      }
      condition {
        test     = "ArnLike"
        variable = "aws:SourceArn"
        values   = ["arn:aws:elasticloadbalancing:ap-northeast-1:${var.account_id}:loadbalancer/app/${local.name}/*"]
      }
    }
  }
}
resource "aws_s3_bucket_policy" "main" {
  for_each   = aws_s3_bucket.main
  bucket     = each.value.id
  policy     = data.aws_iam_policy_document.bucket[each.key].json
  depends_on = [aws_s3_bucket_public_access_block.main]
}
resource "aws_iam_role" "rds_monitor" {
  name = "${local.name}-rds-monitor"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "monitoring.rds.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
    }]
  })
}
resource "aws_iam_role_policy_attachment" "rds_monitor" {
  role       = aws_iam_role.rds_monitor.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonRDSEnhancedMonitoringRole"
}
