output "aws_s3_bucket_main" {
  value = { for k, v in aws_s3_bucket.main : k => { arn = v.arn, id = v.id } }
}

output "aws_s3_bucket_replica" {
  value = { for k, v in aws_s3_bucket.replica : k => { arn = v.arn, id = v.id } }
}

output "ready_aws_s3_bucket_policy_main" {
  value      = [for v in aws_s3_bucket_policy.main : v.id]
  depends_on = [aws_s3_bucket_policy.main]
}
