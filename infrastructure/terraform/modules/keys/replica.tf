terraform {
  required_providers {
    aws = {
      source                = "hashicorp/aws"
      configuration_aliases = [aws.osaka]
    }
  }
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

output "replica_keys" { value = { for k, v in aws_kms_replica_key.main : k => v.arn } }
