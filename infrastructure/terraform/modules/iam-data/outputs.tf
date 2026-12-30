output "aws_iam_role_backup" {
  value = [for v in aws_iam_role.backup : { arn = v.arn }]
}

output "aws_iam_role_malware" {
  value = { for k, v in aws_iam_role.malware : k => { arn = v.arn } }
}

output "aws_iam_role_rds_monitor" {
  value = { arn = aws_iam_role.rds_monitor.arn }
}

output "aws_iam_role_replication" {
  value = [for v in aws_iam_role.replication : { arn = v.arn }]
}

output "aws_iam_role_rotation" {
  value = { for k, v in aws_iam_role.rotation : k => { arn = v.arn } }
}

output "data_aws_iam_policy_document_bucket" {
  value = { for k, v in data.aws_iam_policy_document.bucket : k => { json = v.json } }
}

output "ready_aws_iam_role_policy_malware" {
  value      = [for v in aws_iam_role_policy.malware : v.id]
  depends_on = [aws_iam_role_policy.malware]
}

output "ready_aws_iam_role_policy_replication" {
  value      = [for v in aws_iam_role_policy.replication : v.id]
  depends_on = [aws_iam_role_policy.replication]
}

output "ready_aws_iam_role_policy_rotation" {
  value      = [for v in aws_iam_role_policy.rotation : v.id]
  depends_on = [aws_iam_role_policy.rotation]
}

output "ready_aws_iam_role_policy_attachment_backup" {
  value      = [for v in aws_iam_role_policy_attachment.backup : v.id]
  depends_on = [aws_iam_role_policy_attachment.backup]
}
