variable "bucket_prefix" { type = string }
variable "mfa_key_arn" { type = string }
variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
  validation {
    condition     = alltrue([for k, a in var.runtime_db_secret_arns : contains(["api", "batch", "migration"], k) && can(regex("^arn:aws:secretsmanager:", a))])
    error_message = "Specify only the exact database secret ARNs for API, batch and migration."
  }
}
locals {
  buckets = { for k in ["images", "files", "oplogs", "logs"] : k => "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-${k}" }
  prefix_access = {
    admin = [{ bucket = "images", prefixes = ["products/", "features/"], actions = ["s3:PutObject", "s3:AbortMultipartUpload"] }]
    api   = [{ bucket = "files", prefixes = ["import/products/", "import/prices/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] }]
    batch = [
      { bucket = "files", prefixes = ["inbound/", "work/", "outbound/", "report/", "import/products/", "import/prices/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] },
      { bucket = "oplogs", prefixes = ["operation/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] },
      { bucket = "logs", prefixes = ["www/", "admin/", "api/", "batch/", "aurora/", "vpcflow/", "cloudfront/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] }
    ]
  }
}
data "aws_iam_policy_document" "task_s3" {
  for_each = local.prefix_access
  dynamic "statement" {
    for_each = each.value
    content {
      actions   = statement.value.actions
      resources = [for prefix in statement.value.prefixes : "${local.buckets[statement.value.bucket]}/${prefix}*"]
    }
  }
  dynamic "statement" {
    for_each = each.value
    content {
      actions   = ["s3:ListBucket"]
      resources = [local.buckets[statement.value.bucket]]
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
resource "aws_iam_role_policy" "task_s3" {
  for_each = local.prefix_access
  name     = "data-prefixes"
  role     = aws_iam_role.task[each.key].id
  policy   = data.aws_iam_policy_document.task_s3[each.key].json
}
resource "aws_iam_role_policy" "mfa" {
  name = "mfa-key"
  role = aws_iam_role.task["api"].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = ["kms:Encrypt", "kms:Decrypt", "kms:GenerateDataKey"], Resource = var.mfa_key_arn }]
  })
}
resource "aws_iam_role_policy" "runtime_db" {
  for_each = var.runtime_db_secret_arns
  name     = "database-secret"
  role     = aws_iam_role.task[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["secretsmanager:GetSecretValue"], Resource = each.value },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com" } } }
    ]
  })
}

resource "aws_iam_role_policy" "batch_log_archive" {
  name = "batch-log-archive"
  role = aws_iam_role.task["batch"].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["logs:FilterLogEvents", "logs:DescribeLogStreams"]
      Resource = concat([for s in ["www", "admin", "api", "batch"] : "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/${s}/*"], ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/rds/cluster/${local.name}/postgresql:*"])
    }]
  })
}


# ECS Exec agent runs only in the explicitly enabled production work task.
resource "aws_iam_role_policy" "work_exec" {
  count = var.environment == "prod" ? 1 : 0
  name  = "work-session-audit"
  role  = aws_iam_role.task["work"].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ssmmessages:CreateControlChannel", "ssmmessages:CreateDataChannel", "ssmmessages:OpenControlChannel", "ssmmessages:OpenDataChannel"], Resource = "*" },
      { Effect = "Allow", Action = ["logs:DescribeLogGroups"], Resource = "*" },
      { Effect = "Allow", Action = ["logs:DescribeLogStreams", "logs:CreateLogStream", "logs:PutLogEvents"], Resource = ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/prod/work/app", "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/prod/work/app:log-stream:*"] },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.key_arn }
    ]
  })
}
