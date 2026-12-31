resource "terraform_data" "ready_aws_lambda_function_rotation" {
  input = [var.ready_aws_iam_role_policy_rotation]
}

resource "aws_lambda_function" "rotation" {
  for_each         = var.db_rotation.targets
  function_name    = "${var.local_name}-db-rotation-${each.key}"
  role             = var.aws_iam_role_rotation[each.key].arn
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
      DB_HOST    = var.aws_rds_cluster_main.endpoint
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
  depends_on = [terraform_data.ready_aws_lambda_function_rotation]
}

resource "aws_lambda_permission" "rotation" {
  for_each       = var.db_rotation.targets
  action         = "lambda:InvokeFunction"
  function_name  = aws_lambda_function.rotation[each.key].function_name
  principal      = "secretsmanager.amazonaws.com"
  source_arn     = each.value.secret_arn
  source_account = var.account_id
}
