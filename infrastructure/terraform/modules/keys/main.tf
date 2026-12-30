variable "environment" { type = string }
variable "account_id" { type = string }
resource "aws_kms_key" "main" {
  for_each                = toset(["data", "mfa"])
  description             = "ec-${var.environment}-${each.key}"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  multi_region            = var.environment == "prod"
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat([
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" }
      ], each.key == "data" ? [{
        Effect    = "Allow"
        Principal = { Service = "delivery.logs.amazonaws.com" }
        Action    = ["kms:Encrypt", "kms:Decrypt", "kms:ReEncrypt*", "kms:GenerateDataKey*", "kms:DescribeKey"]
        Resource  = "*"
        Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = "arn:aws:logs:us-east-1:${var.account_id}:*" } }
    }] : [])
  })
  lifecycle { prevent_destroy = true }
}
resource "aws_kms_alias" "main" {
  for_each      = aws_kms_key.main
  name          = "alias/ec-${var.environment}-${each.key}"
  target_key_id = each.value.key_id
}
output "keys" { value = { for k, v in aws_kms_key.main : k => v.arn } }
