output "aws_sqs_queue_job_dlq" {
  value = [for v in aws_sqs_queue.job_dlq : { arn = v.arn, name = v.name }]
}
