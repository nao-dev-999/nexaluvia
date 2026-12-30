resource "terraform_data" "ready_aws_secretsmanager_secret_rotation_rotation" {
  input = [var.ready_aws_lambda_permission_rotation]
}

resource "aws_secretsmanager_secret_rotation" "rotation" {
  for_each            = var.db_rotation.targets
  secret_id           = each.value.secret_arn
  rotation_lambda_arn = var.aws_lambda_function_rotation[each.key].arn
  rotate_immediately  = false
  rotation_rules { automatically_after_days = 30 }
  depends_on = [terraform_data.ready_aws_secretsmanager_secret_rotation_rotation]
}
