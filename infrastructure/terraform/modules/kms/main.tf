resource "aws_kms_key" "main" {
  for_each                = toset(["data", "mfa"])
  description             = "ec-${var.environment}-${each.key}"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  multi_region            = var.environment == "prod"
  policy                  = jsonencode({
    Version   = "2012-10-17"
    Statement = concat([
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" }
      ], [for statement in [{
        Effect    = "Allow"
        Principal = { Service = "delivery.logs.amazonaws.com" }
        Action    = ["kms:Encrypt", "kms:Decrypt", "kms:ReEncrypt*", "kms:GenerateDataKey*", "kms:DescribeKey"]
        Resource  = "*"
        Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = "arn:aws:logs:us-east-1:${var.account_id}:*" } }
        }, {
        Effect    = "Allow"
        Principal = { Service = "logs.ap-northeast-1.amazonaws.com" }
        Action    = ["kms:Encrypt", "kms:Decrypt", "kms:ReEncrypt*", "kms:GenerateDataKey*", "kms:DescribeKey"]
        Resource  = "*"
        Condition = { ArnLike = { "kms:EncryptionContext:aws:logs:arn" = [
          "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/*",
          "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ecs/ec-${var.environment}/*",
          "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/rds/cluster/ec-${var.environment}/postgresql",
          "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/lambda/${var.environment}-job-watch",
          "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/lambda/ec-${var.environment}-*"
        ] } }
    }] : statement if each.key == "data"])
  })
  lifecycle { prevent_destroy = true }
}

resource "aws_kms_alias" "main" {
  for_each      = aws_kms_key.main
  name          = "alias/ec-${var.environment}-${each.key}"
  target_key_id = each.value.key_id
}

resource "aws_kms_replica_key" "main" {
  provider                = aws.osaka
  for_each                = var.environment == "prod" ? aws_kms_key.main : {}
  description             = "ec-${var.environment}-${each.key}-replica"
  primary_key_arn         = each.value.arn
  deletion_window_in_days = 30
  lifecycle { prevent_destroy = true }
}

resource "aws_kms_alias" "replica" {
  provider      = aws.osaka
  for_each      = aws_kms_replica_key.main
  name          = "alias/ec-${var.environment}-${each.key}"
  target_key_id = each.value.key_id
}
