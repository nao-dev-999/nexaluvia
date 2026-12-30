resource "aws_ecr_repository_policy" "prod_release" {
  for_each   = var.release_prod_account_id == null ? toset([]) : toset(["api", "batch", "migration", "www", "admin"])
  repository = "ec-${each.key}"
  policy     = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { AWS = "arn:aws:iam::${var.release_prod_account_id}:role/ec-prod-github-app-release" }
      Action    = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability", "ecr:DescribeImages"]
    }]
  })
  depends_on = [module.identity]
  lifecycle {
    precondition {
      condition     = var.release_prod_account_id != var.account_id
      error_message = "Production must be a separate account."
    }
  }
}
