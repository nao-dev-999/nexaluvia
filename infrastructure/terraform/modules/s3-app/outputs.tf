output "aws_s3_bucket_singapore_canary" {
  value = [for v in aws_s3_bucket.singapore_canary : { arn = v.arn, id = v.id }]
}

output "ready_aws_s3_bucket_policy_singapore_canary" {
  value      = [for v in aws_s3_bucket_policy.singapore_canary : v.id]
  depends_on = [aws_s3_bucket_policy.singapore_canary]
}

output "ready_aws_s3_bucket_public_access_block_singapore_canary" {
  value      = [for v in aws_s3_bucket_public_access_block.singapore_canary : v.id]
  depends_on = [aws_s3_bucket_public_access_block.singapore_canary]
}

output "ready_aws_s3_bucket_server_side_encryption_configuration_singapore_canary" {
  value      = [for v in aws_s3_bucket_server_side_encryption_configuration.singapore_canary : v.id]
  depends_on = [aws_s3_bucket_server_side_encryption_configuration.singapore_canary]
}
