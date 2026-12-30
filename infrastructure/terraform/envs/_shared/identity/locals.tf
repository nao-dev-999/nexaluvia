locals {
  services        = toset(["www", "admin", "api", "batch", "migration", "work", "log-router"])
  name            = "ec-${var.environment}"
  repository_arns = { for k in local.services : k => "arn:aws:ecr:ap-northeast-1:${var.account_id}:repository/ec-${k}" }
  trust           = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ecs-tasks.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
    }]
  })
}
# The non-production account shares repositories; only dev manages them.

locals {
  buckets = { for k in ["images", "files", "oplogs", "logs"] : k => "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-${k}" }
}
