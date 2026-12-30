output "aws_kms_key_audit" {
  value = { arn = aws_kms_key.audit.arn }
}
