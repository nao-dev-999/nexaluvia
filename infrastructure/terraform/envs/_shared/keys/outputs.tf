output "keys" { value = { for k, v in module.kms.aws_kms_key_main : k => v.arn } }

output "replica_keys" { value = { for k, v in module.kms.aws_kms_replica_key_main : k => v.arn } }
