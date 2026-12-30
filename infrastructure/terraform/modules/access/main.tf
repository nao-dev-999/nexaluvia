variable "environment" { type = string }
variable "account_id" { type = string }
variable "identity_center_instance_arn" {
  type    = string
  default = null
}
variable "identity_center_region" {
  type    = string
  default = "ap-northeast-1"
}
variable "identity_center_groups" {
  type    = map(string)
  default = {}
}
variable "approved_infra_policy_arn" {
  type    = string
  default = null
}
variable "oidc_provider_arn" {
  type    = string
  default = null
}
variable "enable_release_roles" {
  type    = bool
  default = false
}
variable "db_operator_secret_arns" {
  type    = set(string)
  default = []
}
locals {
  name    = "ec-${var.environment}"
  account = var.account_id
  roles   = { view = "PT8H", ops = "PT8H", infra = "PT4H", db = "PT4H", audit = "PT8H" }
  sets    = var.identity_center_instance_arn == null ? {} : local.roles
  view = [
    { Effect = "Allow", Action = ["ecs:ListClusters", "ecs:ListServices", "ecs:DescribeClusters", "ecs:DescribeServices", "ecs:ListTaskDefinitions", "elasticloadbalancing:Describe*", "rds:Describe*", "cloudwatch:DescribeAlarms", "cloudwatch:GetMetricData", "cloudwatch:ListMetrics", "states:ListStateMachines", "states:ListExecutions"], Resource = "*" }
  ]
  ops = [
    { Effect = "Allow", Action = ["states:StartExecution"], Resource = "arn:aws:states:ap-northeast-1:${local.account}:stateMachine:${var.environment}-jn-90" },
    { Effect = "Allow", Action = ["states:DescribeExecution", "states:GetExecutionHistory"], Resource = "arn:aws:states:ap-northeast-1:${local.account}:execution:${var.environment}-jn-*:*" },
    { Effect = "Allow", Action = ["scheduler:GetSchedule", "scheduler:UpdateSchedule"], Resource = "arn:aws:scheduler:ap-northeast-1:${local.account}:schedule/${local.name}-jobs/*" },
    { Effect = "Allow", Action = ["iam:PassRole"], Resource = "arn:aws:iam::${local.account}:role/${local.name}-job-scheduler", Condition = { StringEquals = { "iam:PassedToService" = "scheduler.amazonaws.com" } } },
    { Effect = "Allow", Action = ["ecs:UpdateService"], Resource = "arn:aws:ecs:ap-northeast-1:${local.account}:service/${local.name}/*" },
    { Effect = "Allow", Action = ["logs:DescribeLogStreams", "logs:FilterLogEvents", "logs:GetLogEvents"], Resource = ["arn:aws:logs:ap-northeast-1:${local.account}:log-group:/ec/${var.environment}/*", "arn:aws:logs:ap-northeast-1:${local.account}:log-group:/ecs/${local.name}/*"], Condition = { StringEquals = { "aws:RequestedRegion" = "ap-northeast-1" } } },
    { Effect = "Deny", Action = ["logs:FilterLogEvents", "logs:GetLogEvents"], Resource = ["arn:aws:logs:*:${local.account}:log-group:/ec/${var.environment}/work/*", "arn:aws:logs:*:${local.account}:log-group:/ecs/${local.name}/work:*"] }
  ]
  db = [
    { Effect = "Allow", Action = ["ecs:ExecuteCommand"], Resource = ["arn:aws:ecs:ap-northeast-1:${local.account}:cluster/${local.name}", "arn:aws:ecs:ap-northeast-1:${local.account}:task/${local.name}/*"], Condition = { StringEquals = { "ecs:container-name" = "work" } } },
    { Effect = "Allow", Action = ["secretsmanager:GetSecretValue"], Resource = tolist(var.db_operator_secret_arns), Condition = { StringEquals = { "secretsmanager:ResourceTag/DbOperatorId" = "$${aws:PrincipalTag/DbOperatorId}" } } }
  ]
  audit = [
    { Effect = "Allow", Action = ["cloudtrail:DescribeTrails", "cloudtrail:GetTrailStatus", "cloudtrail:LookupEvents", "config:Describe*", "guardduty:Get*", "guardduty:List*", "iam:Get*", "iam:List*", "sso:List*", "sso:Describe*"], Resource = "*" }
  ]
  statements = { view = local.view, ops = concat(local.view, local.ops), infra = concat(local.view, [{ Effect = "Deny", Action = ["iam:CreateUser", "iam:DeleteUser", "iam:CreateAccessKey", "iam:UpdateAccessKey", "cloudtrail:StopLogging", "cloudtrail:DeleteTrail", "cloudtrail:UpdateTrail", "cloudtrail:PutEventSelectors", "config:StopConfigurationRecorder", "guardduty:DeleteDetector", "guardduty:UpdateDetector"], Resource = "*" }]), db = concat(local.view, [local.db[0]], length(var.db_operator_secret_arns) > 0 ? [local.db[1]] : []), audit = concat(local.view, local.audit) }
}
resource "aws_ssoadmin_permission_set" "main" {
  region           = var.identity_center_region
  for_each         = local.sets
  name             = "${local.name}-${each.key}"
  instance_arn     = var.identity_center_instance_arn
  session_duration = each.value
}
resource "aws_ssoadmin_permission_set_inline_policy" "main" {
  region             = var.identity_center_region
  for_each           = aws_ssoadmin_permission_set.main
  instance_arn       = var.identity_center_instance_arn
  permission_set_arn = each.value.arn
  inline_policy      = jsonencode({ Version = "2012-10-17", Statement = local.statements[each.key] })
}
# Infra policy is separately reviewed; never grant AdministratorAccess by default.
resource "aws_ssoadmin_customer_managed_policy_attachment" "infra" {
  region             = var.identity_center_region
  count              = var.identity_center_instance_arn != null && var.approved_infra_policy_arn != null ? 1 : 0
  instance_arn       = var.identity_center_instance_arn
  permission_set_arn = aws_ssoadmin_permission_set.main["infra"].arn
  customer_managed_policy_reference {
    name = basename(var.approved_infra_policy_arn)
    path = "/"
  }
}
resource "aws_ssoadmin_account_assignment" "main" {
  region             = var.identity_center_region
  for_each           = var.identity_center_instance_arn == null ? {} : var.identity_center_groups
  instance_arn       = var.identity_center_instance_arn
  permission_set_arn = aws_ssoadmin_permission_set.main[each.key].arn
  principal_id       = each.value
  principal_type     = "GROUP"
  target_id          = var.account_id
  target_type        = "AWS_ACCOUNT"
  depends_on         = [aws_ssoadmin_permission_set_inline_policy.main, aws_ssoadmin_customer_managed_policy_attachment.infra]
}
resource "aws_iam_role" "release" {
  for_each = var.enable_release_roles ? toset(["build", "deploy"]) : toset([])
  name     = "${local.name}-github-${each.key}"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow", Principal = { Federated = var.oidc_provider_arn }, Action = "sts:AssumeRoleWithWebIdentity"
      Condition = { StringEquals = {
        "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        "token.actions.githubusercontent.com:sub" = "repo:nao-dev-999/nexaluvia:environment:${var.environment}-${each.key}"
      } }
    }]
  })
  lifecycle {
    precondition {
      condition     = var.oidc_provider_arn != null
      error_message = "Provide the account's registered GitHub OIDC provider ARN and protected GitHub environments."
    }
  }
}
resource "aws_iam_role_policy" "build" {
  count = var.enable_release_roles ? 1 : 0
  role  = aws_iam_role.release["build"].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      { Effect = "Allow", Action = ["ecr:BatchCheckLayerAvailability", "ecr:CompleteLayerUpload", "ecr:GetDownloadUrlForLayer", "ecr:BatchGetImage", "ecr:InitiateLayerUpload", "ecr:PutImage", "ecr:UploadLayerPart"], Resource = [for s in ["www", "admin", "api", "batch", "migration", "work", "log-router"] : "arn:aws:ecr:ap-northeast-1:${local.account}:repository/ec-${s}"] }
    ]
  })
}
resource "aws_iam_role_policy" "deploy" {
  count = var.enable_release_roles ? 1 : 0
  role  = aws_iam_role.release["deploy"].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:DescribeTaskDefinition", "ecs:RegisterTaskDefinition", "ecs:ListTaskDefinitions"], Resource = "*" },
      { Effect = "Allow", Action = ["ecs:DescribeServices", "ecs:UpdateService"], Resource = "arn:aws:ecs:ap-northeast-1:${local.account}:service/${local.name}/*" },
      { Effect = "Allow", Action = ["ecs:RunTask"], Resource = "arn:aws:ecs:ap-northeast-1:${local.account}:task-definition/${local.name}-migration:*", Condition = { ArnEquals = { "ecs:cluster" = "arn:aws:ecs:ap-northeast-1:${local.account}:cluster/${local.name}" } } },
      { Effect = "Allow", Action = ["ecs:DescribeTasks"], Resource = "arn:aws:ecs:ap-northeast-1:${local.account}:task/${local.name}/*" },
      { Effect = "Allow", Action = ["iam:PassRole"], Resource = flatten([for s in ["www", "admin", "api", "batch", "migration", "log-router"] : [for k in ["task", "execution"] : "arn:aws:iam::${local.account}:role/${local.name}-${s}-${k}"]]), Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } } }
    ]
  })
}
output "release_role_arns" { value = { for k, v in aws_iam_role.release : k => v.arn } }
