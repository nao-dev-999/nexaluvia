moved {
  from = aws_backup_vault.tokyo
  to   = module.backup.aws_backup_vault.tokyo
}

moved {
  from = aws_backup_vault.osaka
  to   = module.backup.aws_backup_vault.osaka
}

moved {
  from = aws_iam_role.backup
  to   = module.iam.aws_iam_role.backup
}

moved {
  from = aws_iam_role_policy_attachment.backup
  to   = module.iam.aws_iam_role_policy_attachment.backup
}

moved {
  from = aws_backup_plan.main
  to   = module.backup.aws_backup_plan.main
}

moved {
  from = aws_backup_selection.aurora
  to   = module.backup.aws_backup_selection.aurora
}

moved {
  from = aws_s3_bucket.replica
  to   = module.s3.aws_s3_bucket.replica
}

moved {
  from = aws_s3_bucket_public_access_block.replica
  to   = module.s3.aws_s3_bucket_public_access_block.replica
}

moved {
  from = aws_s3_bucket_versioning.replica
  to   = module.s3.aws_s3_bucket_versioning.replica
}

moved {
  from = aws_s3_bucket_server_side_encryption_configuration.replica
  to   = module.s3.aws_s3_bucket_server_side_encryption_configuration.replica
}

moved {
  from = aws_s3_bucket_object_lock_configuration.replica
  to   = module.s3.aws_s3_bucket_object_lock_configuration.replica
}

moved {
  from = aws_iam_role.replication
  to   = module.iam.aws_iam_role.replication
}

moved {
  from = aws_iam_role_policy.replication
  to   = module.iam.aws_iam_role_policy.replication
}

moved {
  from = aws_s3_bucket_replication_configuration.main
  to   = module.s3.aws_s3_bucket_replication_configuration.main
}

moved {
  from = aws_s3_bucket_ownership_controls.replica
  to   = module.s3.aws_s3_bucket_ownership_controls.replica
}

moved {
  from = aws_s3_bucket_policy.replica
  to   = module.s3.aws_s3_bucket_policy.replica
}

moved {
  from = aws_s3_bucket_lifecycle_configuration.replica
  to   = module.s3.aws_s3_bucket_lifecycle_configuration.replica
}

moved {
  from = aws_s3_bucket_lifecycle_configuration.main
  to   = module.s3.aws_s3_bucket_lifecycle_configuration.main
}

moved {
  from = aws_db_subnet_group.main
  to   = module.rds.aws_db_subnet_group.main
}

moved {
  from = aws_rds_cluster_parameter_group.main
  to   = module.rds.aws_rds_cluster_parameter_group.main
}

moved {
  from = aws_rds_cluster.main
  to   = module.rds.aws_rds_cluster.main
}

moved {
  from = aws_rds_cluster_instance.main
  to   = module.rds.aws_rds_cluster_instance.main
}

moved {
  from = aws_elasticache_subnet_group.main
  to   = module.elasticache.aws_elasticache_subnet_group.main
}

moved {
  from = aws_elasticache_parameter_group.main
  to   = module.elasticache.aws_elasticache_parameter_group.main
}

moved {
  from = aws_elasticache_replication_group.main
  to   = module.elasticache.aws_elasticache_replication_group.main
}

moved {
  from = aws_opensearch_domain.main
  to   = module.opensearch.aws_opensearch_domain.main
}

moved {
  from = aws_s3_bucket.main
  to   = module.s3.aws_s3_bucket.main
}

moved {
  from = aws_s3_bucket_public_access_block.main
  to   = module.s3.aws_s3_bucket_public_access_block.main
}

moved {
  from = aws_s3_bucket_ownership_controls.main
  to   = module.s3.aws_s3_bucket_ownership_controls.main
}

moved {
  from = aws_s3_bucket_server_side_encryption_configuration.main
  to   = module.s3.aws_s3_bucket_server_side_encryption_configuration.main
}

moved {
  from = aws_s3_bucket_versioning.main
  to   = module.s3.aws_s3_bucket_versioning.main
}

moved {
  from = aws_s3_bucket_object_lock_configuration.oplogs
  to   = module.s3.aws_s3_bucket_object_lock_configuration.oplogs
}

moved {
  from = aws_cloudwatch_log_group.postgresql
  to   = module.cloudwatch.aws_cloudwatch_log_group.postgresql
}

moved {
  from = aws_iam_role.malware
  to   = module.iam.aws_iam_role.malware
}

moved {
  from = aws_iam_role_policy.malware
  to   = module.iam.aws_iam_role_policy.malware
}

moved {
  from = aws_guardduty_malware_protection_plan.main
  to   = module.guardduty.aws_guardduty_malware_protection_plan.main
}

moved {
  from = aws_cloudwatch_metric_alarm.data
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.data
}

moved {
  from = aws_s3_bucket_policy.main
  to   = module.s3.aws_s3_bucket_policy.main
}

moved {
  from = aws_iam_role.rds_monitor
  to   = module.iam.aws_iam_role.rds_monitor
}

moved {
  from = aws_iam_role_policy_attachment.rds_monitor
  to   = module.iam.aws_iam_role_policy_attachment.rds_monitor
}

moved {
  from = aws_cloudwatch_log_group.rotation
  to   = module.cloudwatch.aws_cloudwatch_log_group.rotation
}

moved {
  from = aws_iam_role.rotation
  to   = module.iam.aws_iam_role.rotation
}

moved {
  from = aws_iam_role_policy.rotation
  to   = module.iam.aws_iam_role_policy.rotation
}

moved {
  from = aws_lambda_function.rotation
  to   = module.lambda.aws_lambda_function.rotation
}

moved {
  from = aws_lambda_permission.rotation
  to   = module.lambda.aws_lambda_permission.rotation
}

moved {
  from = aws_secretsmanager_secret_rotation.rotation
  to   = module.secretsmanager.aws_secretsmanager_secret_rotation.rotation
}
