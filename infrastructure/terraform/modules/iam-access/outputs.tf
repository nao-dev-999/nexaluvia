output "aws_iam_role_app_release" {
  value = [for v in aws_iam_role.app_release : { arn = v.arn }]
}

output "aws_iam_role_drift" {
  value = [for v in aws_iam_role.drift : { arn = v.arn }]
}

output "aws_iam_role_infra_ci" {
  value = { for k, v in aws_iam_role.infra_ci : k => { arn = v.arn } }
}

output "aws_iam_role_release" {
  value = { for k, v in aws_iam_role.release : k => { arn = v.arn } }
}
