data "archive_file" "approval" {
  count       = var.local_approval_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/accounting_approval.py"
  output_path = "${path.root}/.terraform/accounting_approval.zip"
}

data "archive_file" "job_watch" {
  count       = var.local_job_watch_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/job_watch.py"
  output_path = "${path.root}/.terraform/job_watch.zip"
}

data "archive_file" "operator_control" {
  count       = var.enable_operator_control ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/operator_control.py"
  output_path = "${path.root}/.terraform/operator_control.zip"
}

data "archive_file" "screen_maintenance" {
  count       = var.local_screen_maintenance_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/screen_maintenance.py"
  output_path = "${path.root}/.terraform/screen_maintenance.zip"
}

data "archive_file" "security_event" {
  count       = var.local_security_enabled ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/security_event.py"
  output_path = "${path.root}/.terraform/security_event.zip"
}
