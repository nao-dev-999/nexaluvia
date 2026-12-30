locals {
  name    = "ec-${var.environment}"
  account = var.account_id
  roles   = { view = "PT8H", ops = "PT8H", infra = "PT4H", db = "PT4H", audit = "PT8H" }
  sets    = var.identity_center_instance_arn == null ? {} : local.roles
  view    = [
    { Effect = "Allow", Action = ["ecs:ListClusters", "ecs:ListServices", "ecs:DescribeClusters", "ecs:DescribeServices", "ecs:ListTaskDefinitions", "elasticloadbalancing:Describe*", "rds:Describe*", "cloudwatch:DescribeAlarms", "cloudwatch:GetMetricData", "cloudwatch:ListMetrics", "states:ListStateMachines", "states:ListExecutions"], Resource = "*" }
  ]
  ops = [
    { Effect = "Allow", Action = ["lambda:InvokeFunction"], Resource = [for function in ["operator-control", "screen-maintenance"] : "arn:aws:lambda:ap-northeast-1:${local.account}:function:${local.name}-${function}"] },
    { Effect = "Allow", Action = ["states:DescribeExecution", "states:GetExecutionHistory"], Resource = "arn:aws:states:ap-northeast-1:${local.account}:execution:${var.environment}-jn-*:*" },
    { Effect = "Allow", Action = ["scheduler:GetSchedule"], Resource = "arn:aws:scheduler:ap-northeast-1:${local.account}:schedule/${local.name}-jobs/*" },
    { Effect = "Deny", Action = ["ecs:UpdateService", "scheduler:UpdateSchedule", "states:StartExecution", "states:RedriveExecution", "iam:PassRole"], Resource = "*" },
    { Effect = "Allow", Action = ["logs:DescribeLogStreams", "logs:FilterLogEvents", "logs:GetLogEvents"], Resource = ["arn:aws:logs:ap-northeast-1:${local.account}:log-group:/ec/${var.environment}/*", "arn:aws:logs:ap-northeast-1:${local.account}:log-group:/ecs/${local.name}/*"], Condition = { StringEquals = { "aws:RequestedRegion" = "ap-northeast-1" } } },
    { Effect = "Deny", Action = ["logs:FilterLogEvents", "logs:GetLogEvents"], Resource = ["arn:aws:logs:*:${local.account}:log-group:/ec/${var.environment}/work/*", "arn:aws:logs:*:${local.account}:log-group:/ecs/${local.name}/work:*"] }
  ]
  db = [
    { Effect = "Allow", Action = ["ecs:ExecuteCommand"], Resource = ["arn:aws:ecs:ap-northeast-1:${local.account}:cluster/${local.name}", "arn:aws:ecs:ap-northeast-1:${local.account}:task/${local.name}/*"], Condition = { StringEquals = { "ecs:container-name" = "work" } } },
    { Effect = "Allow", Action = ["secretsmanager:GetSecretValue"], Resource = tolist(var.db_operator_secret_arns), Condition = { StringEquals = { "secretsmanager:ResourceTag/DbOperatorId" = "$${aws:PrincipalTag/DbOperatorId}" }, Null = { "aws:PrincipalTag/DbOperatorId" = "false" } } },
    { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.data_key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com", "kms:EncryptionContext:SecretARN" = tolist(var.db_operator_secret_arns) } } },
    { Effect = "Deny", Action = ["ssm:StartSession"], Resource = "*" },
    { Effect = "Allow", Action = ["kms:GenerateDataKey"], Resource = var.data_key_arn }
  ]
  audit = [
    { Effect = "Allow", Action = ["cloudtrail:DescribeTrails", "cloudtrail:GetTrailStatus", "cloudtrail:LookupEvents", "config:Describe*", "guardduty:Get*", "guardduty:List*", "iam:Get*", "iam:List*", "sso:List*", "sso:Describe*"], Resource = "*" }
  ]
  statements = { view = local.view, ops = concat(local.view, local.ops), infra = concat(local.view, [{ Effect = "Deny", Action = ["iam:CreateUser", "iam:DeleteUser", "iam:CreateAccessKey", "iam:UpdateAccessKey", "cloudtrail:StopLogging", "cloudtrail:DeleteTrail", "cloudtrail:UpdateTrail", "cloudtrail:PutEventSelectors", "config:StopConfigurationRecorder", "guardduty:DeleteDetector", "guardduty:UpdateDetector"], Resource = "*" }]), db = concat(local.view, [for i, statement in local.db : statement if i == 3 || (var.environment == "prod" && contains([0, 4], i)) || (length(var.db_operator_secret_arns) > 0 && contains([1, 2], i))]), audit = concat(local.view, local.audit) }
}
