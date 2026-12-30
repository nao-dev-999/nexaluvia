resource "aws_iam_role" "approval" {
  count              = var.local_approval_enabled ? 1 : 0
  name               = var.local_approval_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "approval" {
  count  = var.local_approval_enabled ? 1 : 0
  role   = aws_iam_role.approval[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["dynamodb:PutItem", "dynamodb:GetItem", "dynamodb:UpdateItem"], Resource = var.aws_dynamodb_table_approval[0].arn },
      { Effect = "Allow", Action = "states:SendTaskSuccess", Resource = "*" },
      { Effect = "Allow", Action = "sns:Publish", Resource = var.aws_sns_topic_alert.arn },
      { Effect = "Allow", Action = ["kms:GenerateDataKey", "kms:Decrypt"], Resource = var.aws_kms_key_alert.arn },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${var.aws_cloudwatch_log_group_approval[0].arn}:*" }
    ]
  })
}

resource "aws_iam_role_policy" "workflow_approval" {
  count  = var.local_approval_enabled ? 1 : 0
  role   = aws_iam_role.workflow[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = "lambda:InvokeFunction", Resource = var.aws_lambda_function_approval[0].arn }]
  })
}

resource "aws_iam_role" "deploy" {
  count              = var.environment == "dev" ? 0 : 1
  name               = "${var.local_name}-ecs-deploy"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ecs.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
    }]
  })
}

resource "aws_iam_role_policy_attachment" "deploy" {
  count      = var.environment == "dev" ? 0 : 1
  role       = aws_iam_role.deploy[0].name
  policy_arn = "arn:aws:iam::aws:policy/AmazonECSInfrastructureRolePolicyForLoadBalancers"
}

resource "aws_iam_role" "job_watch" {
  count              = var.local_job_watch_enabled ? 1 : 0
  name               = var.local_job_watch_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "job_watch" {
  count  = var.local_job_watch_enabled ? 1 : 0
  role   = aws_iam_role.job_watch[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["states:ListExecutions"], Resource = [for k in keys(var.local_job_schedules) : var.aws_sfn_state_machine_jobnet[k].arn] },
      { Effect = "Allow", Action = "scheduler:GetSchedule", Resource = [for k, v in var.aws_scheduler_schedule_job : v.arn] },
      { Effect = "Allow", Action = ["dynamodb:PutItem", "dynamodb:DeleteItem"], Resource = var.aws_dynamodb_table_job_watch[0].arn },
      { Effect = "Allow", Action = "cloudwatch:PutMetricData", Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = var.local_job_namespace } } },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${var.aws_cloudwatch_log_group_job_watch[0].arn}:*" }
    ]
  })
}

resource "aws_iam_role" "workflow" {
  count              = length(var.local_job_workflows) > 0 ? 1 : 0
  name               = "${var.local_name}-jobs"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Service = "states.amazonaws.com" }, Action = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = "arn:aws:states:ap-northeast-1:${var.account_id}:stateMachine:${var.environment}-jn-*" } }
    }]
  })
}

resource "aws_iam_role_policy" "workflow" {
  count  = length(var.local_job_workflows) > 0 ? 1 : 0
  role   = aws_iam_role.workflow[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:RunTask"], Resource = "arn:aws:ecs:ap-northeast-1:${var.account_id}:task-definition/${var.local_name}-batch:*", Condition = { ArnEquals = { "ecs:cluster" = var.aws_ecs_cluster_main.arn } } },
      { Effect = "Allow", Action = ["ecs:StopTask", "ecs:DescribeTasks"], Resource = "arn:aws:ecs:ap-northeast-1:${var.account_id}:task/${var.aws_ecs_cluster_main.name}/*" },
      { Effect = "Allow", Action = ["iam:PassRole"], Resource = [var.execution_role_arns["batch"], var.task_role_arns["batch"]], Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } } },
      { Effect = "Allow", Action = ["events:PutTargets", "events:PutRule", "events:DescribeRule"], Resource = "arn:aws:events:ap-northeast-1:${var.account_id}:rule/StepFunctionsGetEventsForECSTaskRule" },
      { Effect = "Allow", Action = ["sns:Publish"], Resource = var.aws_sns_topic_alert.arn },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = var.aws_kms_key_alert.arn },
      { Effect = "Allow", Action = ["logs:CreateLogDelivery", "logs:GetLogDelivery", "logs:UpdateLogDelivery", "logs:DeleteLogDelivery", "logs:ListLogDeliveries", "logs:PutResourcePolicy", "logs:DescribeResourcePolicies", "logs:DescribeLogGroups"], Resource = "*" }
    ]
  })
}

resource "aws_iam_role" "job_scheduler" {
  count              = length(var.local_job_schedules) > 0 ? 1 : 0
  name               = "${var.local_name}-job-scheduler"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Service = "scheduler.amazonaws.com" }, Action = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnEquals = { "aws:SourceArn" = var.aws_scheduler_schedule_group_job[0].arn } }
    }]
  })
}

resource "aws_iam_role_policy" "job_scheduler" {
  count  = length(var.local_job_schedules) > 0 ? 1 : 0
  role   = aws_iam_role.job_scheduler[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["states:StartExecution"], Resource = [for k in keys(var.local_job_schedules) : var.aws_sfn_state_machine_jobnet[k].arn] },
      { Effect = "Allow", Action = ["sqs:SendMessage"], Resource = var.aws_sqs_queue_job_dlq[0].arn }
    ]
  })
}

resource "aws_iam_role" "operator_control" {
  count              = var.enable_operator_control ? 1 : 0
  name               = var.local_operator_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "operator_control" {
  count  = var.enable_operator_control ? 1 : 0
  role   = aws_iam_role.operator_control[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = concat([
      { Effect = "Allow", Action = "ecs:UpdateService", Resource = [for v in var.aws_ecs_service_main : v.id] },
      { Effect = "Allow", Action = ["elasticloadbalancing:ModifyRule"], Resource = [for v in var.aws_lb_listener_rule_maintenance : v.arn] },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${var.aws_cloudwatch_log_group_operator_control[0].arn}:*" }
      ], [for statement in [
        { Effect = "Allow", Action = ["scheduler:GetSchedule", "scheduler:UpdateSchedule"], Resource = [for v in var.aws_scheduler_schedule_job : v.arn] },
        { Effect = "Allow", Action = "iam:PassRole", Resource = try(aws_iam_role.job_scheduler[0].arn, ""), Condition = { StringEquals = { "iam:PassedToService" = "scheduler.amazonaws.com" } } }
        ] : statement if length(var.local_job_schedules) > 0], [for statement in [
        { Effect = "Allow", Action = "states:StartExecution", Resource = try(var.aws_sfn_state_machine_jobnet["90"].arn, "") }
    ] : statement if contains(var.local_job_workflows, "90")])
  })
}

resource "aws_iam_role" "scheduler" {
  count              = var.local_scheduled ? 1 : 0
  name               = "${var.local_name}-shutdown"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{
      Effect    = "Allow", Principal = { Service = "scheduler.amazonaws.com" }, Action = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id }, ArnLike = { "aws:SourceArn" = var.aws_scheduler_schedule_group_shutdown[0].arn } }
    }]
  })
}

resource "aws_iam_role_policy" "scheduler" {
  count  = var.local_scheduled ? 1 : 0
  role   = aws_iam_role.scheduler[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:UpdateService"], Resource = [for svc in var.aws_ecs_service_main : svc.id] },
      { Effect = "Allow", Action = ["rds:StartDBCluster", "rds:StopDBCluster"], Resource = "arn:aws:rds:ap-northeast-1:${var.account_id}:cluster:${var.database_cluster_identifier}" }
    ]
  })
}

resource "aws_iam_role" "screen_maintenance" {
  count              = var.local_screen_maintenance_enabled ? 1 : 0
  name               = var.local_screen_maintenance_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "screen_maintenance" {
  count  = var.local_screen_maintenance_enabled ? 1 : 0
  role   = aws_iam_role.screen_maintenance[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "secretsmanager:GetSecretValue", Resource = var.screen_maintenance_secret_arn },
      { Effect = "Allow", Action = "kms:Decrypt", Resource = var.data_key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com", "kms:EncryptionContext:SecretARN" = var.screen_maintenance_secret_arn } } },
      # AWS requires all-resource ENI permissions for Lambda VPC attachment.
      # Function code itself must never exercise these privileges.
      { Effect = "Allow", Action = local.maintenance_eni_actions, Resource = "*", Condition = { StringEquals = { "aws:RequestedRegion" = "ap-northeast-1" }, Null = { "lambda:SourceFunctionArn" = "true" } } },
      { Effect = "Deny", Action = concat(local.maintenance_eni_actions, ["ec2:DetachNetworkInterface"]), Resource = "*", Condition = { ArnEquals = { "lambda:SourceFunctionArn" = "arn:aws:lambda:ap-northeast-1:${var.account_id}:function:${var.local_screen_maintenance_name}" } } },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${var.aws_cloudwatch_log_group_screen_maintenance[0].arn}:*" }
    ]
  })
}

resource "aws_iam_role" "security_event" {
  count              = var.local_security_enabled ? 1 : 0
  name               = "${var.local_name}-security-events"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "security_event" {
  count  = var.local_security_enabled ? 1 : 0
  role   = aws_iam_role.security_event[0].id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "cloudfront:CreateInvalidation", Resource = var.aws_cloudfront_distribution_main.arn },
      { Effect = "Allow", Action = "sns:Publish", Resource = var.aws_sns_topic_alert.arn },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = var.aws_kms_key_alert.arn },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${var.aws_cloudwatch_log_group_security_event[0].arn}:*" }
    ]
  })
}

resource "aws_iam_role" "synthetics" {
  for_each           = var.local_canaries
  name               = "${var.local_name}-canary-${each.key}"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "synthetics" {
  for_each = var.local_canaries
  role     = aws_iam_role.synthetics[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = concat([
      { Effect = "Allow", Action = ["s3:PutObject", "s3:GetObject"], Resource = "arn:aws:s3:::${var.bucket_names["logs"]}/synthetics/${each.key}/*" },
      { Effect = "Allow", Action = ["s3:GetBucketLocation"], Resource = "arn:aws:s3:::${var.bucket_names["logs"]}" },
      { Effect = "Allow", Action = ["kms:GenerateDataKey", "kms:Decrypt"], Resource = var.data_key_arn, Condition = { StringEquals = { "kms:ViaService" = "s3.ap-northeast-1.amazonaws.com" } } },
      { Effect = "Allow", Action = ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents"], Resource = "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/lambda/cwsyn-${var.environment}-${each.key}-*" },
      { Effect = "Allow", Action = "cloudwatch:PutMetricData", Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = "CloudWatchSynthetics" } } }
    ], [for s in [{ Effect = "Allow", Action = ["ec2:CreateNetworkInterface", "ec2:DescribeNetworkInterfaces", "ec2:DeleteNetworkInterface", "ec2:DescribeSubnets", "ec2:DescribeSecurityGroups", "ec2:DescribeVpcs", "ec2:AssignPrivateIpAddresses", "ec2:UnassignPrivateIpAddresses"], Resource = "*" }] : s if each.value.private])
  })
}

resource "aws_iam_role" "singapore_canary" {
  for_each           = var.local_singapore_canaries
  name               = "${var.local_name}-sg-canary-${each.key}"
  assume_role_policy = jsonencode({ Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }] })
}

resource "aws_iam_role_policy" "singapore_canary" {
  for_each = var.local_singapore_canaries
  role     = aws_iam_role.singapore_canary[each.key].id
  policy   = jsonencode({
    Version   = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["s3:PutObject", "s3:GetObject"], Resource = "${var.aws_s3_bucket_singapore_canary[0].arn}/${each.key}/*" },
      { Effect = "Allow", Action = "s3:GetBucketLocation", Resource = var.aws_s3_bucket_singapore_canary[0].arn },
      { Effect = "Allow", Action = "s3:ListAllMyBuckets", Resource = "*" },
      { Effect = "Allow", Action = ["kms:GenerateDataKey", "kms:Decrypt"], Resource = var.aws_kms_key_singapore_canary[0].arn, Condition = { StringEquals = { "kms:ViaService" = "s3.ap-southeast-1.amazonaws.com" } } },
      { Effect = "Allow", Action = ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents"], Resource = "arn:aws:logs:ap-southeast-1:${var.account_id}:log-group:/aws/lambda/cwsyn-${var.environment}-${each.key}-*" },
      { Effect = "Allow", Action = "cloudwatch:PutMetricData", Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = "CloudWatchSynthetics" } } }
    ]
  })
}
