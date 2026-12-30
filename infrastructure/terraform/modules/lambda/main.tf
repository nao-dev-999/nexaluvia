resource "terraform_data" "ready_aws_lambda_function_approval" {
  input = [var.ready_aws_iam_role_policy_approval]
}

resource "aws_lambda_function" "approval" {
  count            = var.local_approval_enabled ? 1 : 0
  function_name    = var.local_approval_name
  role             = var.aws_iam_role_approval[0].arn
  handler          = "accounting_approval.handler"
  runtime          = "python3.13"
  architectures    = ["arm64"]
  filename         = data.archive_file.approval[0].output_path
  source_code_hash = data.archive_file.approval[0].output_base64sha256
  timeout          = 30
  environment {
    variables = { TABLE = var.aws_dynamodb_table_approval[0].name, TOPIC = var.aws_sns_topic_alert.arn }
  }
  depends_on = [terraform_data.ready_aws_lambda_function_approval]
}

resource "aws_lambda_permission" "approval_api" {
  for_each      = var.aws_apigatewayv2_route_approval
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.approval[0].function_name
  principal     = "apigateway.amazonaws.com"
  source_arn    = "${var.aws_apigatewayv2_api_approval[0].execution_arn}/$default/POST/approvals/*/${each.key}"
}

resource "terraform_data" "ready_aws_lambda_function_job_watch" {
  input = [var.ready_aws_iam_role_policy_job_watch]
}

resource "aws_lambda_function" "job_watch" {
  count                          = var.local_job_watch_enabled ? 1 : 0
  function_name                  = var.local_job_watch_name
  role                           = var.aws_iam_role_job_watch[0].arn
  runtime                        = "python3.13"
  architectures                  = ["arm64"]
  handler                        = "job_watch.handler"
  filename                       = data.archive_file.job_watch[0].output_path
  source_code_hash               = data.archive_file.job_watch[0].output_base64sha256
  timeout                        = 120
  reserved_concurrent_executions = 1
  environment {
    variables = {
      TABLE     = var.aws_dynamodb_table_job_watch[0].name
      NAMESPACE = var.local_job_namespace
      CONFIG    = jsonencode({ for k, v in var.aws_scheduler_schedule_job : k => {
        arn      = var.aws_sfn_state_machine_jobnet[k].arn
        name     = v.name
        group    = v.group_name
        cron     = v.schedule_expression
        deadline = var.environment == "test" ? lookup(var.test_job_deadlines, k, null) : null
      } })
    }
  }
  lifecycle {
    precondition {
      condition     = var.environment != "test" || toset(keys(var.test_job_deadlines)) == toset(keys(var.local_job_schedules))
      error_message = "Test schedules need explicitly approved matching deadline definitions."
    }
  }
  depends_on = [terraform_data.ready_aws_lambda_function_job_watch]
}

resource "aws_lambda_permission" "job_watch" {
  count         = var.local_job_watch_enabled ? 1 : 0
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.job_watch[0].function_name
  principal     = "events.amazonaws.com"
  source_arn    = var.aws_cloudwatch_event_rule_job_watch[0].arn
}

resource "terraform_data" "ready_aws_lambda_function_operator_control" {
  input = [var.ready_aws_iam_role_policy_operator_control]
}

resource "aws_lambda_function" "operator_control" {
  count                          = var.enable_operator_control ? 1 : 0
  function_name                  = var.local_operator_name
  role                           = var.aws_iam_role_operator_control[0].arn
  runtime                        = "python3.13"
  architectures                  = ["arm64"]
  handler                        = "operator_control.handler"
  filename                       = data.archive_file.operator_control[0].output_path
  source_code_hash               = data.archive_file.operator_control[0].output_base64sha256
  timeout                        = 30
  reserved_concurrent_executions = 1
  environment {
    variables = {
      CONFIG = jsonencode({
        cluster        = var.aws_ecs_cluster_main.arn
        services       = { for k in keys(var.local_services) : k => [var.config.task_count, k == "api" ? var.config.api_max : var.config.www_max] }
        schedules      = { for k, v in var.aws_scheduler_schedule_job : k => { name = v.name, arn = var.aws_sfn_state_machine_jobnet[k].arn } }
        schedule_group = try(var.aws_scheduler_schedule_group_job[0].name, null)
        schedule_role  = try(var.aws_iam_role_job_scheduler[0].arn, null)
        manual         = try(var.aws_sfn_state_machine_jobnet["90"].arn, null)
        maintenance    = { for k, v in var.aws_lb_listener_rule_maintenance : k => { arn = v.arn, host = var.hosts[k] } }
      })
    }
  }
  depends_on = [terraform_data.ready_aws_lambda_function_operator_control]
}

resource "terraform_data" "ready_aws_lambda_function_screen_maintenance" {
  input = [var.ready_aws_iam_role_policy_screen_maintenance]
}

resource "aws_lambda_function" "screen_maintenance" {
  count                          = var.local_screen_maintenance_enabled ? 1 : 0
  function_name                  = var.local_screen_maintenance_name
  role                           = var.aws_iam_role_screen_maintenance[0].arn
  runtime                        = "python3.13"
  architectures                  = ["arm64"]
  handler                        = "screen_maintenance.handler"
  filename                       = data.archive_file.screen_maintenance[0].output_path
  source_code_hash               = data.archive_file.screen_maintenance[0].output_base64sha256
  timeout                        = 15
  reserved_concurrent_executions = 1
  vpc_config {
    subnet_ids         = var.network.subnets.app
    security_group_ids = [var.aws_security_group_screen_maintenance[0].id]
  }
  environment {
    variables = {
      REDIS_HOST = var.endpoints.cache
      SECRET_ARN = var.screen_maintenance_secret_arn
    }
  }
  lifecycle {
    precondition {
      condition     = startswith(var.screen_maintenance_secret_arn, "arn:aws:secretsmanager:ap-northeast-1:${var.account_id}:secret:")
      error_message = "Screen maintenance secret must belong to this environment account."
    }
  }
  depends_on = [terraform_data.ready_aws_lambda_function_screen_maintenance]
}

resource "terraform_data" "ready_aws_lambda_function_security_event" {
  input = [var.ready_aws_iam_role_policy_security_event]
}

resource "aws_lambda_function" "security_event" {
  count            = var.local_security_enabled ? 1 : 0
  function_name    = "${var.local_name}-security-events"
  role             = var.aws_iam_role_security_event[0].arn
  runtime          = "python3.13"
  architectures    = ["arm64"]
  handler          = "security_event.handler"
  filename         = data.archive_file.security_event[0].output_path
  source_code_hash = data.archive_file.security_event[0].output_base64sha256
  timeout          = 30
  environment {
    variables = {
      BUCKETS = jsonencode([var.bucket_names["images"], var.bucket_names["files"]])
      IMAGES  = var.bucket_names["images"]
      DIST    = var.aws_cloudfront_distribution_main.id
      TOPIC   = var.aws_sns_topic_alert.arn
    }
  }
  depends_on = [terraform_data.ready_aws_lambda_function_security_event]
}

resource "aws_lambda_permission" "security_event" {
  for_each      = var.aws_cloudwatch_event_rule_security_event
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.security_event[0].function_name
  principal     = "events.amazonaws.com"
  source_arn    = each.value.arn
}
