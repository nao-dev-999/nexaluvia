variable "environment" { type = string }
resource "aws_kms_key" "main" {
  for_each                = toset(["data", "mfa"])
  description             = "ec-${var.environment}-${each.key}"
  enable_key_rotation     = true
  deletion_window_in_days = 30
  multi_region            = var.environment == "prod"
  lifecycle { prevent_destroy = true }
}
resource "aws_kms_alias" "main" {
  for_each      = aws_kms_key.main
  name          = "alias/ec-${var.environment}-${each.key}"
  target_key_id = each.value.key_id
}
output "keys" { value = { for k, v in aws_kms_key.main : k => v.arn } }
