moved {
  from = aws_kms_key.main
  to   = module.kms.aws_kms_key.main
}

moved {
  from = aws_kms_alias.main
  to   = module.kms.aws_kms_alias.main
}

moved {
  from = aws_kms_replica_key.main
  to   = module.kms.aws_kms_replica_key.main
}

moved {
  from = aws_kms_alias.replica
  to   = module.kms.aws_kms_alias.replica
}
