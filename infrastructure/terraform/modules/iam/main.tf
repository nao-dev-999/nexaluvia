resource "aws_iam_role" "execution" {
  for_each           = var.local_services
  name               = "${var.local_name}-${each.key}-execution"
  assume_role_policy = var.local_trust
}

resource "aws_iam_role" "task" {
  for_each           = var.local_services
  name               = "${var.local_name}-${each.key}-task"
  assume_role_policy = var.local_trust
}

resource "aws_iam_role_policy" "execution" {
  for_each = var.local_services
  name     = "execution"
  role     = aws_iam_role.execution[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["ecr:GetAuthorizationToken"]
        Resource = ["*"]
      },
      {
        Effect   = "Allow"
        Action   = ["ecr:BatchCheckLayerAvailability", "ecr:GetDownloadUrlForLayer", "ecr:BatchGetImage"]
        Resource = [var.local_repository_arns[each.key], var.local_repository_arns["log-router"]]
      },
      {
        Effect   = "Allow"
        Action   = ["logs:CreateLogStream", "logs:PutLogEvents"]
        Resource = ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ecs/${var.local_name}/${each.key}:log-stream:*", "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/${each.key}/app:log-stream:*"]
      }
    ]
  })
}

resource "aws_iam_role_policy" "search" {
  for_each = toset(["api", "batch"])
  name     = "search"
  role     = aws_iam_role.task[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["es:ESHttpGet", "es:ESHttpHead", "es:ESHttpPost", "es:ESHttpPut", "es:ESHttpDelete"]
      Resource = "arn:aws:es:ap-northeast-1:${var.account_id}:domain/${var.local_name}/*"
    }]
  })
}

resource "aws_iam_role_policy" "secrets" {
  for_each = { for k, v in var.secret_arns : k => v if length(v) > 0 }
  name     = "secrets"
  role     = aws_iam_role.execution[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["secretsmanager:GetSecretValue"]
        Resource = distinct(values(each.value))
      },
      {
        Effect    = "Allow"
        Action    = ["kms:Decrypt"]
        Resource  = [var.key_arn]
        Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com" } }
      }
    ]
  })
}

resource "aws_iam_role_policy" "firelens" {
  for_each = setsubtract(var.local_services, toset(["log-router"]))
  name     = "firelens"
  role     = aws_iam_role.task[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["logs:CreateLogStream", "logs:PutLogEvents"]
      Resource = ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ecs/${var.local_name}/${each.key}:log-stream:*", "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/${each.key}/*:log-stream:*"]
    }]
  })
}

resource "aws_iam_role_policy" "task_s3" {
  for_each = local.prefix_access
  name     = "data-prefixes"
  role     = aws_iam_role.task[each.key].id
  policy   = data.aws_iam_policy_document.task_s3[each.key].json
}

resource "aws_iam_role_policy" "mfa" {
  name   = "mfa-key"
  role   = aws_iam_role.task["api"].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = ["kms:Encrypt", "kms:Decrypt", "kms:GenerateDataKey"], Resource = var.mfa_key_arn }]
  })
}

resource "aws_iam_role_policy" "runtime_db" {
  for_each = var.runtime_db_secret_arns
  name     = "database-secret"
  role     = aws_iam_role.task[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["secretsmanager:GetSecretValue"], Resource = each.value },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com" } } }
    ]
  })
}

resource "aws_iam_role_policy" "batch_log_archive" {
  name   = "batch-log-archive"
  role   = aws_iam_role.task["batch"].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["logs:FilterLogEvents", "logs:DescribeLogStreams"]
      Resource = concat([for s in ["www", "admin", "api", "batch"] : "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/${s}/*"], ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/rds/cluster/${var.local_name}/postgresql:*"])
    }]
  })
}


# ECS Exec agent runs only in the explicitly enabled production work task.

resource "aws_iam_role_policy" "work_exec" {
  count  = var.environment == "prod" ? 1 : 0
  name   = "work-session-audit"
  role   = aws_iam_role.task["work"].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ssmmessages:CreateControlChannel", "ssmmessages:CreateDataChannel", "ssmmessages:OpenControlChannel", "ssmmessages:OpenDataChannel"], Resource = "*" },
      { Effect = "Allow", Action = ["logs:DescribeLogGroups"], Resource = "*" },
      { Effect = "Allow", Action = ["logs:DescribeLogStreams", "logs:CreateLogStream", "logs:PutLogEvents"], Resource = ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/prod/work/app", "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/prod/work/app:log-stream:*"] },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.key_arn }
    ]
  })
}
