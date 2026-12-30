resource "terraform_data" "ready_aws_sfn_state_machine_jobnet" {
  input = [var.ready_aws_iam_role_policy_workflow, var.ready_aws_iam_role_policy_workflow_approval]
}

resource "aws_sfn_state_machine" "jobnet" {
  for_each   = var.local_job_workflows
  name       = "${var.environment}-jn-${each.key}"
  role_arn   = var.aws_iam_role_workflow[0].arn
  type       = "STANDARD"
  definition = templatefile("${path.module}/jobs/jn-${each.key}.json.tftpl", {
    cluster_arn         = var.aws_ecs_cluster_main.arn
    batch_task          = var.aws_ecs_task_definition_job["batch"].arn
    subnets_json        = jsonencode(var.network.subnets.app)
    batch_sg            = var.network.sg_ids.batch
    alert_topic         = var.aws_sns_topic_alert.arn
    approval_enabled    = tostring(var.local_approval_enabled)
    approval_lambda_arn = try(var.aws_lambda_function_approval[0].arn, "arn:aws:lambda:ap-northeast-1:${var.account_id}:function:${var.local_approval_name}")
  })
  logging_configuration {
    log_destination        = "${var.aws_cloudwatch_log_group_workflow[each.key].arn}:*"
    include_execution_data = false
    level                  = "ERROR"
  }
  depends_on = [terraform_data.ready_aws_sfn_state_machine_jobnet]
}
