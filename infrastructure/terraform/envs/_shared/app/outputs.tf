output "accounting_approval" {
  value = local.approval_enabled ? {
    endpoint    = module.api_gateway.aws_apigatewayv2_api_approval[0].api_endpoint
    confirm_arn = "${module.api_gateway.aws_apigatewayv2_api_approval[0].execution_arn}/$default/POST/approvals/*/confirm"
    approve_arn = "${module.api_gateway.aws_apigatewayv2_api_approval[0].execution_arn}/$default/POST/approvals/*/approve"
  } : null
}

output "distribution_arn" { value = module.cloudfront.aws_cloudfront_distribution_main.arn }

output "distribution_id" { value = module.cloudfront.aws_cloudfront_distribution_main.id }

output "jobnet_arns" { value = { for k, v in module.stepfunctions.aws_sfn_state_machine_jobnet : k => v.arn } }

output "alb_arn" { value = module.alb.aws_lb_main.arn }

output "alb_dns_name" { value = module.alb.aws_lb_main.dns_name }

output "cluster_name" { value = module.ecs.aws_ecs_cluster_main.name }

output "alert_topic_arn" { value = module.sns.aws_sns_topic_alert.arn }

output "alert_high_topic_arn" { value = local.high_topic_arn }

output "operator_control_arn" { value = try(module.lambda.aws_lambda_function_operator_control[0].arn, null) }

# Reserved rules are dormant until toggled by the constrained operator Lambda.
# Webhook priority 5 is intentionally kept above the public maintenance rule.

output "screen_maintenance_arn" { value = try(module.lambda.aws_lambda_function_screen_maintenance[0].arn, null) }

output "job_task_definition_arns" { value = { for k, v in module.ecs.aws_ecs_task_definition_job : k => v.arn } }

output "work_exec" {
  value = local.work_exec_enabled ? {
    cluster         = module.ecs.aws_ecs_cluster_main.arn
    task_definition = module.ecs.aws_ecs_task_definition_job["work"].arn
    subnets         = var.network.subnets.app
    security_group  = var.network.sg_ids.work
  } : null
}

output "release_context" {
  value = {
    images            = var.images
    cluster           = module.ecs.aws_ecs_cluster_main.name
    service_tasks     = { for name, task in module.ecs.aws_ecs_task_definition_main : name => task.arn }
    migration_task    = try(module.ecs.aws_ecs_task_definition_job["migration"].arn, null)
    migration_subnets = var.network.subnets.app
    migration_sg      = var.network.sg_ids.migration
    static_bucket     = var.bucket_names["static"]
  }
}
