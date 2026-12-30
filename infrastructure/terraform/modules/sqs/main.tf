resource "aws_sqs_queue" "job_dlq" {
  count                     = length(var.local_job_schedules) > 0 ? 1 : 0
  name                      = "${var.local_name}-job-dlq"
  sqs_managed_sse_enabled   = true
  message_retention_seconds = 1209600
}
