resource "aws_ssoadmin_permission_set" "main" {
  region           = var.identity_center_region
  for_each         = var.local_sets
  name             = "${var.local_name}-${each.key}"
  instance_arn     = var.identity_center_instance_arn
  session_duration = each.value
}

resource "aws_ssoadmin_permission_set_inline_policy" "main" {
  region             = var.identity_center_region
  for_each           = aws_ssoadmin_permission_set.main
  instance_arn       = var.identity_center_instance_arn
  permission_set_arn = each.value.arn
  inline_policy      = jsonencode({ Version = "2012-10-17", Statement = var.local_statements[each.key] })
}
# Infra policy is separately reviewed; never grant AdministratorAccess by default.

resource "aws_ssoadmin_customer_managed_policy_attachment" "infra" {
  region             = var.identity_center_region
  count              = var.identity_center_instance_arn != null && var.approved_infra_policy_arn != null ? 1 : 0
  instance_arn       = var.identity_center_instance_arn
  permission_set_arn = aws_ssoadmin_permission_set.main["infra"].arn
  customer_managed_policy_reference {
    name = basename(var.approved_infra_policy_arn)
    path = "/"
  }
}

resource "aws_ssoadmin_account_assignment" "main" {
  region             = var.identity_center_region
  for_each           = var.identity_center_instance_arn == null ? {} : var.identity_center_groups
  instance_arn       = var.identity_center_instance_arn
  permission_set_arn = aws_ssoadmin_permission_set.main[each.key].arn
  principal_id       = each.value
  principal_type     = "GROUP"
  target_id          = var.account_id
  target_type        = "AWS_ACCOUNT"
  depends_on         = [aws_ssoadmin_permission_set_inline_policy.main, aws_ssoadmin_customer_managed_policy_attachment.infra]
}
