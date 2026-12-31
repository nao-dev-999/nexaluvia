output "aws_kms_key_main" {
  value = { for k, v in aws_kms_key.main : k => { arn = v.arn, key_id = v.key_id } }
}

output "aws_kms_replica_key_main" {
  value = { for k, v in aws_kms_replica_key.main : k => { arn = v.arn, key_id = v.key_id } }
}
