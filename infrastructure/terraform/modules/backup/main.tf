resource "aws_backup_vault" "tokyo" {
  count       = var.environment == "prod" ? 1 : 0
  name        = var.local_name
  kms_key_arn = var.key_arn
  lifecycle { prevent_destroy = true }
}

resource "aws_backup_vault" "osaka" {
  provider    = aws.osaka
  count       = var.environment == "prod" ? 1 : 0
  name        = var.local_name
  kms_key_arn = var.replica_key_arn
  lifecycle { prevent_destroy = true }
}

resource "aws_backup_plan" "main" {
  count = var.environment == "prod" ? 1 : 0
  name  = var.local_name
  rule {
    rule_name         = "daily-aurora-copy"
    target_vault_name = aws_backup_vault.tokyo[0].name
    schedule          = "cron(0 0 * * ? *)"
    lifecycle { delete_after = 1 }
    copy_action {
      destination_vault_arn = aws_backup_vault.osaka[0].arn
      lifecycle { delete_after = 7 }
    }
  }
}

resource "terraform_data" "ready_aws_backup_selection_aurora" {
  input = [var.ready_aws_iam_role_policy_attachment_backup]
}

resource "aws_backup_selection" "aurora" {
  count        = var.environment == "prod" ? 1 : 0
  name         = "aurora"
  plan_id      = aws_backup_plan.main[0].id
  iam_role_arn = var.aws_iam_role_backup[0].arn
  resources    = [var.aws_rds_cluster_main.arn]
  depends_on   = [terraform_data.ready_aws_backup_selection_aurora]
}
