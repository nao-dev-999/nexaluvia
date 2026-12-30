resource "aws_kms_key" "edge_alert" {
  provider                = aws.global
  count                   = var.environment == "dev" ? 0 : 1
  description             = "${var.local_name} edge alert encryption"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  policy                  = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = ["kms:Decrypt", "kms:GenerateDataKey*"], Resource = "*" }
    ]
  })
}

resource "aws_kms_key" "alert" {
  description             = "${var.local_name} alarm encryption"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  policy                  = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" },
      {
        Effect    = "Allow"
        Principal = { Service = "cloudwatch.amazonaws.com" }
        Action    = ["kms:Decrypt", "kms:GenerateDataKey*"]
        Resource  = "*"
      }
    ]
  })
}

resource "aws_kms_key" "singapore_canary" {
  provider                = aws.singapore
  count                   = var.local_singapore_enabled ? 1 : 0
  description             = "${var.local_name} Singapore canary artifacts"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  policy                  = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }, Action = "kms:*", Resource = "*" },
      { Effect = "Allow", Principal = { Service = "cloudwatch.amazonaws.com" }, Action = ["kms:GenerateDataKey*", "kms:Decrypt"], Resource = "*", Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } } }
    ]
  })
}
