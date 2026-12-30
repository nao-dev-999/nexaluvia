variable "environment" { type = string }
variable "names" { type = set(string) }
variable "key_arn" { type = string }
variable "replica_key_arn" { type = string }
variable "rotation_lambda_arns" { type = map(string) }
resource "aws_secretsmanager_secret" "main" {
  for_each                = var.names
  name                    = "ec-${var.environment}/${each.key}"
  kms_key_id              = var.key_arn
  recovery_window_in_days = 30
  dynamic "replica" {
    for_each = var.environment == "prod" ? [1] : []
    content {
      region     = "ap-northeast-3"
      kms_key_id = var.replica_key_arn
    }
  }
  lifecycle { prevent_destroy = true }
}
# Values and rotation functions must be provisioned separately before enabling rotation.
resource "aws_secretsmanager_secret_rotation" "main" {
  for_each            = var.rotation_lambda_arns
  secret_id           = aws_secretsmanager_secret.main[each.key].id
  rotation_lambda_arn = each.value
  rotate_immediately  = false
  rotation_rules { automatically_after_days = 30 }
}
output "arns" { value = { for k, v in aws_secretsmanager_secret.main : k => v.arn } }
