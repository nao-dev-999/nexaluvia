variable "db_rotation" {
  type = object({
    layer_arn = optional(string)
    targets = optional(map(object({
      secret_arn = string
      username   = string
      dbname     = string
    })), {})
  })
  default = {}
  validation {
    condition = alltrue([for k, v in var.db_rotation.targets :
      contains(["api", "batch", "migration", "readonly"], k) && v.username == "ec_${k}" &&
      can(regex("^[a-zA-Z0-9_]+$", v.dbname)) && can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", v.secret_arn))
    ]) && (length(var.db_rotation.targets) == 0 || var.db_rotation.layer_arn != null)
    error_message = "Only approved ec_* accounts and exact Tokyo secret ARNs are allowed; specify the tested psycopg/RDS CA Lambda layer."
  }
}
data "archive_file" "rotation" {
  count       = length(var.db_rotation.targets) > 0 ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/db_rotation.py"
  output_path = "${path.root}/.terraform/db_rotation.zip"
}
resource "aws_cloudwatch_log_group" "rotation" {
  for_each          = var.db_rotation.targets
  name              = "/aws/lambda/${local.name}-db-rotation-${each.key}"
  retention_in_days = 14
  kms_key_id        = var.key_arn
}
resource "aws_iam_role" "rotation" {
  for_each = var.db_rotation.targets
  name     = "${local.name}-db-rotation-${each.key}"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "rotation" {
  for_each = var.db_rotation.targets
  role     = aws_iam_role.rotation[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["secretsmanager:DescribeSecret", "secretsmanager:GetSecretValue", "secretsmanager:PutSecretValue", "secretsmanager:UpdateSecretVersionStage"], Resource = each.value.secret_arn },
      { Effect = "Allow", Action = "secretsmanager:GetRandomPassword", Resource = "*" },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = var.key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com" } } },
      { Effect = "Allow", Action = ["ec2:CreateNetworkInterface", "ec2:DescribeNetworkInterfaces", "ec2:DeleteNetworkInterface", "ec2:AssignPrivateIpAddresses", "ec2:UnassignPrivateIpAddresses", "ec2:DescribeSubnets"], Resource = "*" },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${aws_cloudwatch_log_group.rotation[each.key].arn}:*" }
    ]
  })
}
resource "aws_lambda_function" "rotation" {
  for_each         = var.db_rotation.targets
  function_name    = "${local.name}-db-rotation-${each.key}"
  role             = aws_iam_role.rotation[each.key].arn
  runtime          = "python3.13"
  architectures    = ["arm64"]
  handler          = "db_rotation.handler"
  layers           = [var.db_rotation.layer_arn]
  filename         = data.archive_file.rotation[0].output_path
  source_code_hash = data.archive_file.rotation[0].output_base64sha256
  timeout          = 60
  vpc_config {
    subnet_ids         = var.network.subnets.app
    security_group_ids = [var.network.sg_ids["db-rotation"]]
  }
  environment {
    variables = {
      DB_HOST    = aws_rds_cluster.main.endpoint
      DB_USER    = each.value.username
      DB_NAME    = each.value.dbname
      SECRET_ARN = each.value.secret_arn
      CA_BUNDLE  = "/opt/certs/global-bundle.pem"
    }
  }
  lifecycle {
    precondition {
      condition     = startswith(each.value.secret_arn, "arn:aws:secretsmanager:ap-northeast-1:${var.account_id}:secret:ec-${var.environment}/db/")
      error_message = "Secret must belong to this environment and account."
    }
  }
  depends_on = [aws_iam_role_policy.rotation]
}
resource "aws_lambda_permission" "rotation" {
  for_each       = var.db_rotation.targets
  action         = "lambda:InvokeFunction"
  function_name  = aws_lambda_function.rotation[each.key].function_name
  principal      = "secretsmanager.amazonaws.com"
  source_arn     = each.value.secret_arn
  source_account = var.account_id
}
resource "aws_secretsmanager_secret_rotation" "rotation" {
  for_each            = var.db_rotation.targets
  secret_id           = each.value.secret_arn
  rotation_lambda_arn = aws_lambda_function.rotation[each.key].arn
  rotate_immediately  = false
  rotation_rules { automatically_after_days = 30 }
  depends_on = [aws_lambda_permission.rotation]
}
