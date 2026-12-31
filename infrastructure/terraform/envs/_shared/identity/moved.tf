moved {
  from = aws_ecr_repository.main
  to   = module.ecr.aws_ecr_repository.main
}

moved {
  from = aws_iam_role.execution
  to   = module.iam.aws_iam_role.execution
}

moved {
  from = aws_iam_role.task
  to   = module.iam.aws_iam_role.task
}

moved {
  from = aws_iam_role_policy.execution
  to   = module.iam.aws_iam_role_policy.execution
}

moved {
  from = aws_iam_role_policy.search
  to   = module.iam.aws_iam_role_policy.search
}

moved {
  from = aws_iam_role_policy.secrets
  to   = module.iam.aws_iam_role_policy.secrets
}

moved {
  from = aws_iam_role_policy.firelens
  to   = module.iam.aws_iam_role_policy.firelens
}

moved {
  from = aws_iam_role_policy.task_s3
  to   = module.iam.aws_iam_role_policy.task_s3
}

moved {
  from = aws_iam_role_policy.mfa
  to   = module.iam.aws_iam_role_policy.mfa
}

moved {
  from = aws_iam_role_policy.runtime_db
  to   = module.iam.aws_iam_role_policy.runtime_db
}

moved {
  from = aws_iam_role_policy.batch_log_archive
  to   = module.iam.aws_iam_role_policy.batch_log_archive
}

moved {
  from = aws_iam_role_policy.work_exec
  to   = module.iam.aws_iam_role_policy.work_exec
}
