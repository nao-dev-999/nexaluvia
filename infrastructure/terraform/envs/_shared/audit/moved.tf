moved {
  from = aws_kms_key.audit
  to   = module.kms.aws_kms_key.audit
}

moved {
  from = aws_s3_bucket.audit
  to   = module.s3.aws_s3_bucket.audit
}

moved {
  from = aws_s3_bucket_public_access_block.audit
  to   = module.s3.aws_s3_bucket_public_access_block.audit
}

moved {
  from = aws_s3_bucket_ownership_controls.audit
  to   = module.s3.aws_s3_bucket_ownership_controls.audit
}

moved {
  from = aws_s3_bucket_versioning.audit
  to   = module.s3.aws_s3_bucket_versioning.audit
}

moved {
  from = aws_s3_bucket_server_side_encryption_configuration.audit
  to   = module.s3.aws_s3_bucket_server_side_encryption_configuration.audit
}

moved {
  from = aws_s3_bucket_policy.audit
  to   = module.s3.aws_s3_bucket_policy.audit
}

moved {
  from = aws_cloudtrail.audit
  to   = module.cloudtrail.aws_cloudtrail.audit
}

moved {
  from = aws_guardduty_detector.main
  to   = module.guardduty.aws_guardduty_detector.main
}

moved {
  from = aws_guardduty_detector_feature.main
  to   = module.guardduty.aws_guardduty_detector_feature.main
}

moved {
  from = aws_iam_role.config
  to   = module.iam.aws_iam_role.config
}

moved {
  from = aws_iam_role_policy_attachment.config
  to   = module.iam.aws_iam_role_policy_attachment.config
}

moved {
  from = aws_iam_role_policy.delivery
  to   = module.iam.aws_iam_role_policy.delivery
}

moved {
  from = aws_config_configuration_recorder.main
  to   = module.config.aws_config_configuration_recorder.main
}

moved {
  from = aws_config_delivery_channel.main
  to   = module.config.aws_config_delivery_channel.main
}

moved {
  from = aws_config_configuration_recorder_status.main
  to   = module.config.aws_config_configuration_recorder_status.main
}

moved {
  from = aws_s3_bucket_lifecycle_configuration.audit
  to   = module.s3.aws_s3_bucket_lifecycle_configuration.audit
}

moved {
  from = aws_config_config_rule.baseline
  to   = module.config.aws_config_config_rule.baseline
}

moved {
  from = aws_s3_account_public_access_block.main
  to   = module.s3.aws_s3_account_public_access_block.main
}

moved {
  from = aws_guardduty_detector_feature.runtime
  to   = module.guardduty.aws_guardduty_detector_feature.runtime
}
