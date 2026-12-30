output "release_role_arns" { value = { for k, v in module.iam.aws_iam_role_release : k => v.arn } }

output "drift_role_arn" { value = try(module.iam.aws_iam_role_drift[0].arn, null) }

# App releases use Terraform's app root, not direct unmanaged ECS updates.
# This policy is reviewed in the account before enabling the release workflow.

output "app_release_role_arn" { value = try(module.iam.aws_iam_role_app_release[0].arn, null) }

# Separate plan and apply OIDC identities. The account owner supplies reviewed
# policies scoped to the root state, dedicated plan bucket/KMS and resources.

output "infra_ci_role_arns" { value = { for k, v in module.iam.aws_iam_role_infra_ci : k => v.arn } }
