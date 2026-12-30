output "aws_iam_role_approval" {
  value = [for v in aws_iam_role.approval : { arn = v.arn }]
}

output "aws_iam_role_deploy" {
  value = [for v in aws_iam_role.deploy : { arn = v.arn }]
}

output "aws_iam_role_job_scheduler" {
  value = [for v in aws_iam_role.job_scheduler : { arn = v.arn }]
}

output "aws_iam_role_job_watch" {
  value = [for v in aws_iam_role.job_watch : { arn = v.arn }]
}

output "aws_iam_role_operator_control" {
  value = [for v in aws_iam_role.operator_control : { arn = v.arn }]
}

output "aws_iam_role_scheduler" {
  value = [for v in aws_iam_role.scheduler : { arn = v.arn }]
}

output "aws_iam_role_screen_maintenance" {
  value = [for v in aws_iam_role.screen_maintenance : { arn = v.arn }]
}

output "aws_iam_role_security_event" {
  value = [for v in aws_iam_role.security_event : { arn = v.arn }]
}

output "aws_iam_role_singapore_canary" {
  value = { for k, v in aws_iam_role.singapore_canary : k => { arn = v.arn } }
}

output "aws_iam_role_synthetics" {
  value = { for k, v in aws_iam_role.synthetics : k => { arn = v.arn } }
}

output "aws_iam_role_workflow" {
  value = [for v in aws_iam_role.workflow : { arn = v.arn }]
}

output "ready_aws_iam_role_policy_approval" {
  value      = [for v in aws_iam_role_policy.approval : v.id]
  depends_on = [aws_iam_role_policy.approval]
}

output "ready_aws_iam_role_policy_job_scheduler" {
  value      = [for v in aws_iam_role_policy.job_scheduler : v.id]
  depends_on = [aws_iam_role_policy.job_scheduler]
}

output "ready_aws_iam_role_policy_job_watch" {
  value      = [for v in aws_iam_role_policy.job_watch : v.id]
  depends_on = [aws_iam_role_policy.job_watch]
}

output "ready_aws_iam_role_policy_operator_control" {
  value      = [for v in aws_iam_role_policy.operator_control : v.id]
  depends_on = [aws_iam_role_policy.operator_control]
}

output "ready_aws_iam_role_policy_scheduler" {
  value      = [for v in aws_iam_role_policy.scheduler : v.id]
  depends_on = [aws_iam_role_policy.scheduler]
}

output "ready_aws_iam_role_policy_screen_maintenance" {
  value      = [for v in aws_iam_role_policy.screen_maintenance : v.id]
  depends_on = [aws_iam_role_policy.screen_maintenance]
}

output "ready_aws_iam_role_policy_security_event" {
  value      = [for v in aws_iam_role_policy.security_event : v.id]
  depends_on = [aws_iam_role_policy.security_event]
}

output "ready_aws_iam_role_policy_singapore_canary" {
  value      = [for v in aws_iam_role_policy.singapore_canary : v.id]
  depends_on = [aws_iam_role_policy.singapore_canary]
}

output "ready_aws_iam_role_policy_synthetics" {
  value      = [for v in aws_iam_role_policy.synthetics : v.id]
  depends_on = [aws_iam_role_policy.synthetics]
}

output "ready_aws_iam_role_policy_workflow" {
  value      = [for v in aws_iam_role_policy.workflow : v.id]
  depends_on = [aws_iam_role_policy.workflow]
}

output "ready_aws_iam_role_policy_workflow_approval" {
  value      = [for v in aws_iam_role_policy.workflow_approval : v.id]
  depends_on = [aws_iam_role_policy.workflow_approval]
}

output "ready_aws_iam_role_policy_attachment_deploy" {
  value      = [for v in aws_iam_role_policy_attachment.deploy : v.id]
  depends_on = [aws_iam_role_policy_attachment.deploy]
}
