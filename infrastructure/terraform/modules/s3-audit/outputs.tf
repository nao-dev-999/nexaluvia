output "aws_s3_bucket_audit" {
  value = { id = aws_s3_bucket.audit.id }
}

output "ready_aws_s3_bucket_ownership_controls_audit" {
  value      = aws_s3_bucket_ownership_controls.audit.id
  depends_on = [aws_s3_bucket_ownership_controls.audit]
}

output "ready_aws_s3_bucket_policy_audit" {
  value      = aws_s3_bucket_policy.audit.id
  depends_on = [aws_s3_bucket_policy.audit]
}

output "ready_aws_s3_bucket_server_side_encryption_configuration_audit" {
  value      = aws_s3_bucket_server_side_encryption_configuration.audit.id
  depends_on = [aws_s3_bucket_server_side_encryption_configuration.audit]
}
