moved {
  from = aws_ssoadmin_permission_set.main
  to   = module.identity_center.aws_ssoadmin_permission_set.main
}

moved {
  from = aws_ssoadmin_permission_set_inline_policy.main
  to   = module.identity_center.aws_ssoadmin_permission_set_inline_policy.main
}

moved {
  from = aws_ssoadmin_customer_managed_policy_attachment.infra
  to   = module.identity_center.aws_ssoadmin_customer_managed_policy_attachment.infra
}

moved {
  from = aws_ssoadmin_account_assignment.main
  to   = module.identity_center.aws_ssoadmin_account_assignment.main
}

moved {
  from = aws_iam_role.release
  to   = module.iam.aws_iam_role.release
}

moved {
  from = aws_iam_role_policy.build
  to   = module.iam.aws_iam_role_policy.build
}

moved {
  from = aws_iam_role_policy.deploy
  to   = module.iam.aws_iam_role_policy.deploy
}

moved {
  from = aws_iam_role.drift
  to   = module.iam.aws_iam_role.drift
}

moved {
  from = aws_iam_role_policy_attachment.drift
  to   = module.iam.aws_iam_role_policy_attachment.drift
}

moved {
  from = aws_iam_role_policy.drift_guard
  to   = module.iam.aws_iam_role_policy.drift_guard
}

moved {
  from = aws_iam_role.app_release
  to   = module.iam.aws_iam_role.app_release
}

moved {
  from = aws_iam_role_policy_attachment.app_release
  to   = module.iam.aws_iam_role_policy_attachment.app_release
}

moved {
  from = aws_iam_role_policy.app_release_guard
  to   = module.iam.aws_iam_role_policy.app_release_guard
}

moved {
  from = aws_iam_role.infra_ci
  to   = module.iam.aws_iam_role.infra_ci
}

moved {
  from = aws_iam_role_policy_attachment.infra_ci
  to   = module.iam.aws_iam_role_policy_attachment.infra_ci
}

moved {
  from = aws_iam_role_policy.infra_ci_guard
  to   = module.iam.aws_iam_role_policy.infra_ci_guard
}
