variable "environment" { type = string }
variable "account_id" { type = string }
variable "key_arn" { type = string }
variable "secret_arns" {
  type    = map(map(string))
  default = {}
}
locals {
  services        = toset(["www", "admin", "api", "batch", "migration", "work", "log-router"])
  name            = "ec-${var.environment}"
  repository_arns = { for k in local.services : k => "arn:aws:ecr:ap-northeast-1:${var.account_id}:repository/ec-${k}" }
  trust = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ecs-tasks.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
    }]
  })
}
# The non-production account shares repositories; only dev manages them.
resource "aws_ecr_repository" "main" {
  for_each             = contains(["dev", "prod"], var.environment) ? local.services : toset([])
  name                 = "ec-${each.key}"
  image_tag_mutability = "IMMUTABLE"
  image_scanning_configuration { scan_on_push = true }
  encryption_configuration { encryption_type = "AES256" }
  lifecycle { prevent_destroy = true }
}
resource "aws_iam_role" "execution" {
  for_each           = local.services
  name               = "${local.name}-${each.key}-execution"
  assume_role_policy = local.trust
}
resource "aws_iam_role" "task" {
  for_each           = local.services
  name               = "${local.name}-${each.key}-task"
  assume_role_policy = local.trust
}
resource "aws_iam_role_policy" "execution" {
  for_each = local.services
  name     = "execution"
  role     = aws_iam_role.execution[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["ecr:GetAuthorizationToken"]
        Resource = ["*"]
      },
      {
        Effect   = "Allow"
        Action   = ["ecr:BatchCheckLayerAvailability", "ecr:GetDownloadUrlForLayer", "ecr:BatchGetImage"]
        Resource = [local.repository_arns[each.key], local.repository_arns["log-router"]]
      },
      {
        Effect   = "Allow"
        Action   = ["logs:CreateLogStream", "logs:PutLogEvents"]
        Resource = ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ecs/${local.name}/${each.key}:log-stream:*", "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/${each.key}/app:log-stream:*"]
      }
    ]
  })
}
resource "aws_iam_role_policy" "search" {
  for_each = toset(["api", "batch"])
  name     = "search"
  role     = aws_iam_role.task[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["es:ESHttpGet", "es:ESHttpHead", "es:ESHttpPost", "es:ESHttpPut", "es:ESHttpDelete"]
      Resource = "arn:aws:es:ap-northeast-1:${var.account_id}:domain/${local.name}/*"
    }]
  })
}
output "execution_role_arns" {
  value = { for k, v in aws_iam_role.execution : k => v.arn }
}
output "task_role_arns" {
  value = { for k, v in aws_iam_role.task : k => v.arn }
}

resource "aws_iam_role_policy" "secrets" {
  for_each = { for k, v in var.secret_arns : k => v if length(v) > 0 }
  name     = "secrets"
  role     = aws_iam_role.execution[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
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
  for_each = setsubtract(local.services, toset(["log-router"]))
  name     = "firelens"
  role     = aws_iam_role.task[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["logs:CreateLogStream", "logs:PutLogEvents"]
      Resource = ["arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ecs/${local.name}/${each.key}:log-stream:*", "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/ec/${var.environment}/${each.key}/*:log-stream:*"]
    }]
  })
}
