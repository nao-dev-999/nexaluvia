resource "aws_iam_role" "release" {
  for_each           = var.enable_release_roles ? toset(["build", "deploy"]) : toset([])
  name               = "${var.local_name}-github-${each.key}"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Federated = var.oidc_provider_arn }, Action = "sts:AssumeRoleWithWebIdentity"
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
  count  = var.enable_release_roles ? 1 : 0
  role   = aws_iam_role.release["build"].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      { Effect = "Allow", Action = ["ecr:BatchCheckLayerAvailability", "ecr:CompleteLayerUpload", "ecr:GetDownloadUrlForLayer", "ecr:BatchGetImage", "ecr:DescribeImages", "ecr:InitiateLayerUpload", "ecr:PutImage", "ecr:UploadLayerPart"], Resource = [for s in ["www", "admin", "api", "batch", "migration", "work", "log-router"] : "arn:aws:ecr:ap-northeast-1:${var.local_account}:repository/ec-${s}"] }
    ]
  })
}

resource "aws_iam_role_policy" "deploy" {
  count  = var.enable_release_roles ? 1 : 0
  role   = aws_iam_role.release["deploy"].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:DescribeTaskDefinition", "ecs:RegisterTaskDefinition", "ecs:ListTaskDefinitions"], Resource = "*" },
      { Effect = "Allow", Action = ["ecs:DescribeServices", "ecs:UpdateService"], Resource = "arn:aws:ecs:ap-northeast-1:${var.local_account}:service/${var.local_name}/*" },
      { Effect = "Allow", Action = ["ecs:RunTask"], Resource = "arn:aws:ecs:ap-northeast-1:${var.local_account}:task-definition/${var.local_name}-migration:*", Condition = { ArnEquals = { "ecs:cluster" = "arn:aws:ecs:ap-northeast-1:${var.local_account}:cluster/${var.local_name}" } } },
      { Effect = "Allow", Action = ["ecs:DescribeTasks"], Resource = "arn:aws:ecs:ap-northeast-1:${var.local_account}:task/${var.local_name}/*" },
      { Effect = "Allow", Action = ["iam:PassRole"], Resource = flatten([for s in ["www", "admin", "api", "batch", "migration", "log-router"] : [for k in ["task", "execution"] : "arn:aws:iam::${var.local_account}:role/${var.local_name}-${s}-${k}"]]), Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } } }
    ]
  })
}

resource "aws_iam_role" "drift" {
  count              = var.approved_drift_policy_arn == null ? 0 : 1
  name               = "${var.local_name}-github-drift"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Federated = var.oidc_provider_arn }, Action = "sts:AssumeRoleWithWebIdentity"
      Condition = { StringEquals = {
        "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        "token.actions.githubusercontent.com:sub" = "repo:nao-dev-999/nexaluvia:environment:${var.environment}-drift"
      } }
    }]
  })
  lifecycle {
    precondition {
      condition     = var.oidc_provider_arn != null && startswith(var.approved_drift_policy_arn, "arn:aws:iam::${var.account_id}:policy/")
      error_message = "Provide an approved account-specific read-only policy and OIDC provider."
    }
  }
}

resource "aws_iam_role_policy_attachment" "drift" {
  count      = var.approved_drift_policy_arn == null ? 0 : 1
  role       = aws_iam_role.drift[0].name
  policy_arn = var.approved_drift_policy_arn
}
# Defense in depth against inadvertent attachment of broad administrator policies.

resource "aws_iam_role_policy" "drift_guard" {
  count  = var.approved_drift_policy_arn == null ? 0 : 1
  role   = aws_iam_role.drift[0].name
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Deny", Action = ["iam:PassRole", "sts:AssumeRole", "secretsmanager:GetSecretValue", "s3:PutObject", "s3:DeleteObject*", "lambda:InvokeFunction", "ecs:RunTask", "ecs:ExecuteCommand", "states:StartExecution", "ssm:StartSession"], Resource = "*" }]
  })
}

resource "aws_iam_role" "app_release" {
  count                = var.approved_app_release_policy_arn == null ? 0 : 1
  name                 = "${var.local_name}-github-app-release"
  max_session_duration = 14400
  assume_role_policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Federated = var.oidc_provider_arn }, Action = "sts:AssumeRoleWithWebIdentity"
      Condition = { StringEquals = {
        "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        "token.actions.githubusercontent.com:sub" = "repo:nao-dev-999/nexaluvia:environment:${var.environment}-app-release"
      } }
    }]
  })
  lifecycle {
    precondition {
      condition     = var.oidc_provider_arn != null && startswith(var.approved_app_release_policy_arn, "arn:aws:iam::${var.account_id}:policy/")
      error_message = "Provide an approved account-specific app release policy and OIDC provider."
    }
  }
}

resource "aws_iam_role_policy_attachment" "app_release" {
  count      = var.approved_app_release_policy_arn == null ? 0 : 1
  role       = aws_iam_role.app_release[0].name
  policy_arn = var.approved_app_release_policy_arn
}

resource "aws_iam_role_policy" "app_release_guard" {
  count  = var.approved_app_release_policy_arn == null ? 0 : 1
  role   = aws_iam_role.app_release[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Deny", Action = ["secretsmanager:GetSecretValue", "secretsmanager:PutSecretValue", "iam:CreateUser", "iam:CreateAccessKey", "iam:UpdateAccessKey", "iam:CreateRole", "iam:PutRolePolicy", "iam:AttachRolePolicy", "iam:UpdateAssumeRolePolicy", "iam:CreatePolicy", "iam:CreatePolicyVersion", "iam:SetDefaultPolicyVersion", "ecs:ExecuteCommand", "ssm:StartSession", "states:StartExecution", "cloudtrail:StopLogging", "guardduty:DeleteDetector"], Resource = "*" }
    ]
  })
}

resource "aws_iam_role" "infra_ci" {
  for_each             = var.approved_infra_ci_policy_arns
  name                 = "${var.local_name}-github-infra-${each.key}"
  max_session_duration = 14400
  assume_role_policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Federated = var.oidc_provider_arn }, Action = "sts:AssumeRoleWithWebIdentity"
      Condition = { StringEquals = {
        "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        "token.actions.githubusercontent.com:sub" = "repo:nao-dev-999/nexaluvia:environment:${var.environment}-infra-${each.key}"
      } }
    }]
  })
  lifecycle {
    precondition {
      condition     = var.oidc_provider_arn != null && startswith(each.value, "arn:aws:iam::${var.account_id}:policy/")
      error_message = "Provide account-specific reviewed infrastructure CI policies and OIDC."
    }
  }
}

resource "aws_iam_role_policy_attachment" "infra_ci" {
  for_each   = var.approved_infra_ci_policy_arns
  role       = aws_iam_role.infra_ci[each.key].name
  policy_arn = each.value
}

resource "aws_iam_role_policy" "infra_ci_guard" {
  for_each = var.approved_infra_ci_policy_arns
  role     = aws_iam_role.infra_ci[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect = "Deny"
      Action = concat(["iam:CreateUser", "iam:CreateAccessKey", "iam:UpdateAccessKey", "secretsmanager:GetSecretValue", "secretsmanager:PutSecretValue"],
      each.key == "plan" ? ["iam:PassRole", "ecs:RunTask", "ecs:UpdateService", "states:StartExecution", "ecs:ExecuteCommand", "ssm:StartSession"] : [])
      Resource = "*"
    }]
  })
}
