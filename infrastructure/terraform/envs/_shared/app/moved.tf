moved {
  from = aws_dynamodb_table.approval
  to   = module.dynamodb.aws_dynamodb_table.approval
}

moved {
  from = aws_cloudwatch_log_group.approval
  to   = module.cloudwatch.aws_cloudwatch_log_group.approval
}

moved {
  from = aws_iam_role.approval
  to   = module.iam.aws_iam_role.approval
}

moved {
  from = aws_iam_role_policy.approval
  to   = module.iam.aws_iam_role_policy.approval
}

moved {
  from = aws_lambda_function.approval
  to   = module.lambda.aws_lambda_function.approval
}

moved {
  from = aws_apigatewayv2_api.approval
  to   = module.api_gateway.aws_apigatewayv2_api.approval
}

moved {
  from = aws_apigatewayv2_integration.approval
  to   = module.api_gateway.aws_apigatewayv2_integration.approval
}

moved {
  from = aws_apigatewayv2_route.approval
  to   = module.api_gateway.aws_apigatewayv2_route.approval
}

moved {
  from = aws_apigatewayv2_stage.approval
  to   = module.api_gateway.aws_apigatewayv2_stage.approval
}

moved {
  from = aws_lambda_permission.approval_api
  to   = module.lambda.aws_lambda_permission.approval_api
}

moved {
  from = aws_iam_role_policy.workflow_approval
  to   = module.iam.aws_iam_role_policy.workflow_approval
}

moved {
  from = aws_cloudwatch_metric_alarm.target_unhealthy
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.target_unhealthy
}

moved {
  from = aws_cloudwatch_metric_alarm.tasks_zero
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.tasks_zero
}

moved {
  from = aws_cloudwatch_metric_alarm.task_shortage
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.task_shortage
}

moved {
  from = aws_cloudwatch_metric_alarm.acm
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.acm
}

moved {
  from = aws_sns_topic.edge_alert
  to   = module.sns.aws_sns_topic.edge_alert
}

moved {
  from = aws_sns_topic_subscription.edge_alert
  to   = module.sns.aws_sns_topic_subscription.edge_alert
}

moved {
  from = aws_cloudwatch_metric_alarm.edge_acm
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.edge_acm
}

moved {
  from = aws_kms_key.edge_alert
  to   = module.kms.aws_kms_key.edge_alert
}

moved {
  from = aws_sns_topic_policy.edge_alert
  to   = module.sns.aws_sns_topic_policy.edge_alert
}

moved {
  from = aws_cloudwatch_log_metric_filter.business
  to   = module.cloudwatch.aws_cloudwatch_log_metric_filter.business
}

moved {
  from = aws_cloudwatch_metric_alarm.business
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.business
}

moved {
  from = aws_cloudwatch_metric_alarm.authorization_failure
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.authorization_failure
}

moved {
  from = aws_cloudwatch_metric_alarm.orders
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.orders
}

moved {
  from = aws_cloudwatch_log_metric_filter.application_error
  to   = module.cloudwatch.aws_cloudwatch_log_metric_filter.application_error
}

moved {
  from = aws_cloudwatch_metric_alarm.application_error
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.application_error
}

moved {
  from = aws_cloudwatch_log_metric_filter.browser_error
  to   = module.cloudwatch.aws_cloudwatch_log_metric_filter.browser_error
}

moved {
  from = aws_cloudwatch_metric_alarm.browser_error
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.browser_error
}

moved {
  from = aws_lb_target_group.alternate
  to   = module.alb.aws_lb_target_group.alternate
}

moved {
  from = aws_iam_role.deploy
  to   = module.iam.aws_iam_role.deploy
}

moved {
  from = aws_iam_role_policy_attachment.deploy
  to   = module.iam.aws_iam_role_policy_attachment.deploy
}

moved {
  from = aws_cloudwatch_dashboard.main
  to   = module.cloudwatch.aws_cloudwatch_dashboard.main
}

moved {
  from = aws_cloudwatch_metric_alarm.deploy_5xx
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.deploy_5xx
}

moved {
  from = aws_cloudwatch_metric_alarm.deploy_slow
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.deploy_slow
}

moved {
  from = aws_acm_certificate.alb
  to   = module.acm.aws_acm_certificate.alb
}

moved {
  from = aws_acm_certificate.edge
  to   = module.acm.aws_acm_certificate.edge
}

moved {
  from = aws_route53_record.acm
  to   = module.route53.aws_route53_record.acm
}

moved {
  from = aws_acm_certificate_validation.alb
  to   = module.acm.aws_acm_certificate_validation.alb
}

moved {
  from = aws_acm_certificate_validation.edge
  to   = module.acm.aws_acm_certificate_validation.edge
}

moved {
  from = aws_route53_zone.private
  to   = module.route53.aws_route53_zone.private
}

moved {
  from = aws_route53_record.private
  to   = module.route53.aws_route53_record.private
}

moved {
  from = aws_cloudfront_vpc_origin.alb
  to   = module.cloudfront.aws_cloudfront_vpc_origin.alb
}

moved {
  from = aws_cloudfront_origin_access_control.s3
  to   = module.cloudfront.aws_cloudfront_origin_access_control.s3
}

moved {
  from = aws_cloudfront_origin_request_policy.dynamic
  to   = module.cloudfront.aws_cloudfront_origin_request_policy.dynamic
}

moved {
  from = aws_cloudfront_function.images
  to   = module.cloudfront.aws_cloudfront_function.images
}

moved {
  from = aws_cloudfront_cache_policy.static
  to   = module.cloudfront.aws_cloudfront_cache_policy.static
}

moved {
  from = aws_cloudfront_distribution.main
  to   = module.cloudfront.aws_cloudfront_distribution.main
}

moved {
  from = aws_route53_record.www
  to   = module.route53.aws_route53_record.www
}

moved {
  from = aws_cloudwatch_log_delivery_source.cloudfront
  to   = module.cloudwatch.aws_cloudwatch_log_delivery_source.cloudfront
}

moved {
  from = aws_cloudwatch_log_delivery_destination.cloudfront
  to   = module.cloudwatch.aws_cloudwatch_log_delivery_destination.cloudfront
}

moved {
  from = aws_cloudwatch_log_delivery.cloudfront
  to   = module.cloudwatch.aws_cloudwatch_log_delivery.cloudfront
}

moved {
  from = aws_cloudwatch_log_group.classified
  to   = module.cloudwatch.aws_cloudwatch_log_group.classified
}

moved {
  from = aws_cloudwatch_event_rule.guardduty
  to   = module.eventbridge.aws_cloudwatch_event_rule.guardduty
}

moved {
  from = aws_cloudwatch_log_group.guardduty
  to   = module.cloudwatch.aws_cloudwatch_log_group.guardduty
}

moved {
  from = aws_cloudwatch_log_resource_policy.guardduty
  to   = module.cloudwatch.aws_cloudwatch_log_resource_policy.guardduty
}

moved {
  from = aws_cloudwatch_event_target.guardduty
  to   = module.eventbridge.aws_cloudwatch_event_target.guardduty
}

moved {
  from = aws_cloudwatch_log_metric_filter.guardduty
  to   = module.cloudwatch.aws_cloudwatch_log_metric_filter.guardduty
}

moved {
  from = aws_cloudwatch_metric_alarm.guardduty
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.guardduty
}

moved {
  from = aws_dynamodb_table.job_watch
  to   = module.dynamodb.aws_dynamodb_table.job_watch
}

moved {
  from = aws_cloudwatch_log_group.job_watch
  to   = module.cloudwatch.aws_cloudwatch_log_group.job_watch
}

moved {
  from = aws_iam_role.job_watch
  to   = module.iam.aws_iam_role.job_watch
}

moved {
  from = aws_iam_role_policy.job_watch
  to   = module.iam.aws_iam_role_policy.job_watch
}

moved {
  from = aws_lambda_function.job_watch
  to   = module.lambda.aws_lambda_function.job_watch
}

moved {
  from = aws_cloudwatch_event_rule.job_watch
  to   = module.eventbridge.aws_cloudwatch_event_rule.job_watch
}

moved {
  from = aws_lambda_permission.job_watch
  to   = module.lambda.aws_lambda_permission.job_watch
}

moved {
  from = aws_cloudwatch_event_target.job_watch
  to   = module.eventbridge.aws_cloudwatch_event_target.job_watch
}

moved {
  from = aws_cloudwatch_metric_alarm.job_watch
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.job_watch
}

moved {
  from = aws_cloudwatch_log_group.workflow
  to   = module.cloudwatch.aws_cloudwatch_log_group.workflow
}

moved {
  from = aws_iam_role.workflow
  to   = module.iam.aws_iam_role.workflow
}

moved {
  from = aws_iam_role_policy.workflow
  to   = module.iam.aws_iam_role_policy.workflow
}

moved {
  from = aws_sfn_state_machine.jobnet
  to   = module.stepfunctions.aws_sfn_state_machine.jobnet
}

moved {
  from = aws_sqs_queue.job_dlq
  to   = module.sqs.aws_sqs_queue.job_dlq
}

moved {
  from = aws_scheduler_schedule_group.job
  to   = module.scheduler.aws_scheduler_schedule_group.job
}

moved {
  from = aws_iam_role.job_scheduler
  to   = module.iam.aws_iam_role.job_scheduler
}

moved {
  from = aws_iam_role_policy.job_scheduler
  to   = module.iam.aws_iam_role_policy.job_scheduler
}

moved {
  from = aws_scheduler_schedule.job
  to   = module.scheduler.aws_scheduler_schedule.job
}

moved {
  from = aws_cloudwatch_metric_alarm.job_dlq
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.job_dlq
}

moved {
  from = aws_cloudwatch_metric_alarm.job_failure
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.job_failure
}

moved {
  from = aws_lb.main
  to   = module.alb.aws_lb.main
}

moved {
  from = aws_lb_target_group.main
  to   = module.alb.aws_lb_target_group.main
}

moved {
  from = aws_lb_listener.main
  to   = module.alb.aws_lb_listener.main
}

moved {
  from = aws_lb_listener_rule.www
  to   = module.alb.aws_lb_listener_rule.www
}

moved {
  from = aws_lb_listener_rule.admin
  to   = module.alb.aws_lb_listener_rule.admin
}

moved {
  from = aws_lb_listener_rule.api
  to   = module.alb.aws_lb_listener_rule.api
}

moved {
  from = aws_ecs_cluster.main
  to   = module.ecs.aws_ecs_cluster.main
}

moved {
  from = aws_cloudwatch_log_group.main
  to   = module.cloudwatch.aws_cloudwatch_log_group.main
}

moved {
  from = aws_ecs_task_definition.main
  to   = module.ecs.aws_ecs_task_definition.main
}

moved {
  from = aws_ecs_service.main
  to   = module.ecs.aws_ecs_service.main
}

moved {
  from = aws_appautoscaling_target.main
  to   = module.ecs.aws_appautoscaling_target.main
}

moved {
  from = aws_appautoscaling_policy.cpu
  to   = module.ecs.aws_appautoscaling_policy.cpu
}

moved {
  from = aws_lb_listener_rule.webhook
  to   = module.alb.aws_lb_listener_rule.webhook
}

moved {
  from = aws_lb_listener_rule.admin_canary
  to   = module.alb.aws_lb_listener_rule.admin_canary
}

moved {
  from = aws_sns_topic.alert
  to   = module.sns.aws_sns_topic.alert
}

moved {
  from = aws_sns_topic_subscription.email
  to   = module.sns.aws_sns_topic_subscription.email
}

moved {
  from = aws_cloudwatch_metric_alarm.latency
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.latency
}

moved {
  from = aws_cloudwatch_metric_alarm.errors
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.errors
}

moved {
  from = aws_cloudwatch_metric_alarm.ecs_cpu
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.ecs_cpu
}

moved {
  from = aws_kms_key.alert
  to   = module.kms.aws_kms_key.alert
}

moved {
  from = aws_sns_topic_policy.alert
  to   = module.sns.aws_sns_topic_policy.alert
}

moved {
  from = aws_cloudwatch_metric_alarm.ecs_memory
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.ecs_memory
}

moved {
  from = aws_cloudwatch_metric_alarm.elb_errors
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.elb_errors
}

moved {
  from = aws_cloudwatch_metric_alarm.vpn
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.vpn
}

moved {
  from = aws_sns_topic.high
  to   = module.sns.aws_sns_topic.high
}

moved {
  from = aws_sns_topic_policy.high
  to   = module.sns.aws_sns_topic_policy.high
}

moved {
  from = aws_sns_topic_subscription.high
  to   = module.sns.aws_sns_topic_subscription.high
}

moved {
  from = aws_cloudwatch_metric_alarm.utilization_warn
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.utilization_warn
}

moved {
  from = aws_cloudwatch_composite_alarm.utilization_warn
  to   = module.cloudwatch.aws_cloudwatch_composite_alarm.utilization_warn
}

moved {
  from = aws_cloudwatch_log_group.operator_control
  to   = module.cloudwatch.aws_cloudwatch_log_group.operator_control
}

moved {
  from = aws_iam_role.operator_control
  to   = module.iam.aws_iam_role.operator_control
}

moved {
  from = aws_iam_role_policy.operator_control
  to   = module.iam.aws_iam_role_policy.operator_control
}

moved {
  from = aws_lambda_function.operator_control
  to   = module.lambda.aws_lambda_function.operator_control
}

moved {
  from = aws_lb_listener_rule.maintenance
  to   = module.alb.aws_lb_listener_rule.maintenance
}

moved {
  from = aws_scheduler_schedule_group.shutdown
  to   = module.scheduler.aws_scheduler_schedule_group.shutdown
}

moved {
  from = aws_iam_role.scheduler
  to   = module.iam.aws_iam_role.scheduler
}

moved {
  from = aws_iam_role_policy.scheduler
  to   = module.iam.aws_iam_role_policy.scheduler
}

moved {
  from = aws_scheduler_schedule.shutdown
  to   = module.scheduler.aws_scheduler_schedule.shutdown
}

moved {
  from = aws_security_group.screen_maintenance
  to   = module.security_group.aws_security_group.screen_maintenance
}

moved {
  from = aws_vpc_security_group_egress_rule.maintenance_cache
  to   = module.security_group.aws_vpc_security_group_egress_rule.maintenance_cache
}

moved {
  from = aws_vpc_security_group_ingress_rule.maintenance_cache
  to   = module.security_group.aws_vpc_security_group_ingress_rule.maintenance_cache
}

moved {
  from = aws_vpc_security_group_egress_rule.maintenance_https
  to   = module.security_group.aws_vpc_security_group_egress_rule.maintenance_https
}

moved {
  from = aws_cloudwatch_log_group.screen_maintenance
  to   = module.cloudwatch.aws_cloudwatch_log_group.screen_maintenance
}

moved {
  from = aws_iam_role.screen_maintenance
  to   = module.iam.aws_iam_role.screen_maintenance
}

moved {
  from = aws_iam_role_policy.screen_maintenance
  to   = module.iam.aws_iam_role_policy.screen_maintenance
}

moved {
  from = aws_lambda_function.screen_maintenance
  to   = module.lambda.aws_lambda_function.screen_maintenance
}

moved {
  from = aws_cloudwatch_log_group.security_event
  to   = module.cloudwatch.aws_cloudwatch_log_group.security_event
}

moved {
  from = aws_iam_role.security_event
  to   = module.iam.aws_iam_role.security_event
}

moved {
  from = aws_iam_role_policy.security_event
  to   = module.iam.aws_iam_role_policy.security_event
}

moved {
  from = aws_lambda_function.security_event
  to   = module.lambda.aws_lambda_function.security_event
}

moved {
  from = aws_cloudwatch_event_rule.security_event
  to   = module.eventbridge.aws_cloudwatch_event_rule.security_event
}

moved {
  from = aws_lambda_permission.security_event
  to   = module.lambda.aws_lambda_permission.security_event
}

moved {
  from = aws_cloudwatch_event_target.security_event
  to   = module.eventbridge.aws_cloudwatch_event_target.security_event
}

moved {
  from = aws_iam_role.synthetics
  to   = module.iam.aws_iam_role.synthetics
}

moved {
  from = aws_iam_role_policy.synthetics
  to   = module.iam.aws_iam_role_policy.synthetics
}

moved {
  from = aws_synthetics_canary.main
  to   = module.synthetics.aws_synthetics_canary.main
}

moved {
  from = aws_cloudwatch_metric_alarm.synthetics
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.synthetics
}

moved {
  from = aws_kms_key.singapore_canary
  to   = module.kms.aws_kms_key.singapore_canary
}

moved {
  from = aws_s3_bucket.singapore_canary
  to   = module.s3.aws_s3_bucket.singapore_canary
}

moved {
  from = aws_s3_bucket_public_access_block.singapore_canary
  to   = module.s3.aws_s3_bucket_public_access_block.singapore_canary
}

moved {
  from = aws_s3_bucket_server_side_encryption_configuration.singapore_canary
  to   = module.s3.aws_s3_bucket_server_side_encryption_configuration.singapore_canary
}

moved {
  from = aws_s3_bucket_policy.singapore_canary
  to   = module.s3.aws_s3_bucket_policy.singapore_canary
}

moved {
  from = aws_s3_bucket_lifecycle_configuration.singapore_canary
  to   = module.s3.aws_s3_bucket_lifecycle_configuration.singapore_canary
}

moved {
  from = aws_iam_role.singapore_canary
  to   = module.iam.aws_iam_role.singapore_canary
}

moved {
  from = aws_iam_role_policy.singapore_canary
  to   = module.iam.aws_iam_role_policy.singapore_canary
}

moved {
  from = aws_synthetics_canary.singapore
  to   = module.synthetics.aws_synthetics_canary.singapore
}

moved {
  from = aws_sns_topic.singapore_canary
  to   = module.sns.aws_sns_topic.singapore_canary
}

moved {
  from = aws_sns_topic_policy.singapore_canary
  to   = module.sns.aws_sns_topic_policy.singapore_canary
}

moved {
  from = aws_sns_topic_subscription.singapore_canary
  to   = module.sns.aws_sns_topic_subscription.singapore_canary
}

moved {
  from = aws_cloudwatch_metric_alarm.singapore_canary
  to   = module.cloudwatch.aws_cloudwatch_metric_alarm.singapore_canary
}

moved {
  from = aws_cloudwatch_log_group.job
  to   = module.cloudwatch.aws_cloudwatch_log_group.job
}

moved {
  from = aws_ecs_task_definition.job
  to   = module.ecs.aws_ecs_task_definition.job
}

moved {
  from = aws_wafv2_ip_set.viewer
  to   = module.waf.aws_wafv2_ip_set.viewer
}

moved {
  from = aws_wafv2_ip_set.webhook
  to   = module.waf.aws_wafv2_ip_set.webhook
}

moved {
  from = aws_wafv2_web_acl.main
  to   = module.waf.aws_wafv2_web_acl.main
}

moved {
  from = aws_cloudwatch_log_group.waf
  to   = module.cloudwatch.aws_cloudwatch_log_group.waf
}

moved {
  from = aws_wafv2_web_acl_logging_configuration.main
  to   = module.waf.aws_wafv2_web_acl_logging_configuration.main
}
