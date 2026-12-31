output "bucket_id" {
  value      = aws_s3_bucket.access_logs.id
  depends_on = [aws_s3_bucket_policy.access_logs, aws_s3_bucket_server_side_encryption_configuration.access_logs]
}
