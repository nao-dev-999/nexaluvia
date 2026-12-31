resource "aws_cloudwatch_log_group" "flow" {
  name              = "/vpc/${var.local_name}/flow"
  retention_in_days = 90
}
