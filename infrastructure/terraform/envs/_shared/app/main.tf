module "acm" {
  source                 = "../../../modules/acm"
  hosts                  = var.hosts
  aws_route53_record_acm = module.route53.aws_route53_record_acm
  providers              = { aws = aws, aws.global = aws.global }
}

module "alb" {
  source                             = "../../../modules/alb"
  local_services                     = local.services
  local_name                         = local.name
  network                            = var.network
  environment                        = var.environment
  bucket_names                       = var.bucket_names
  config                             = var.config
  aws_acm_certificate_validation_alb = module.acm.aws_acm_certificate_validation_alb
  hosts                              = var.hosts
  office_cidrs                       = var.office_cidrs
  local_canaries                     = local.canaries
  enable_operator_control            = var.enable_operator_control
}

module "api_gateway" {
  source                       = "../../../modules/api-gateway"
  local_approval_enabled       = local.approval_enabled
  local_approval_name          = local.approval_name
  approval_access_log_arn      = module.cloudwatch.approval_access_log_arn
  aws_lambda_function_approval = module.lambda.aws_lambda_function_approval
}

module "cloudfront" {
  source                              = "../../../modules/cloudfront"
  ready_aws_lb_listener_main          = module.alb.ready_aws_lb_listener_main
  aws_lb_main                         = module.alb.aws_lb_main
  local_name                          = local.name
  aws_wafv2_web_acl_main              = module.waf.aws_wafv2_web_acl_main
  aws_acm_certificate_validation_edge = module.acm.aws_acm_certificate_validation_edge
  hosts                               = var.hosts
  bucket_names                        = var.bucket_names
}

module "cloudwatch" {
  source                           = "../../../modules/cloudwatch"
  local_approval_enabled           = local.approval_enabled
  local_approval_name              = local.approval_name
  data_key_arn                     = var.data_key_arn
  aws_lb_main                      = module.alb.aws_lb_main
  aws_sns_topic_alert              = module.sns.aws_sns_topic_alert
  local_availability_groups        = local.availability_groups
  local_name                       = local.name
  aws_ecs_cluster_main             = module.ecs.aws_ecs_cluster_main
  local_active_services            = local.active_services
  local_high_topic_arn             = local.high_topic_arn
  config                           = var.config
  aws_acm_certificate_alb          = module.acm.aws_acm_certificate_alb
  environment                      = var.environment
  aws_acm_certificate_edge         = module.acm.aws_acm_certificate_edge
  aws_sns_topic_edge_alert         = module.sns.aws_sns_topic_edge_alert
  local_business_filters           = local.business_filters
  local_job_namespace              = local.job_namespace
  local_business_enabled           = local.business_enabled
  local_firelens_enabled           = local.firelens_enabled
  local_app_errors                 = local.app_errors
  browser_error_threshold          = var.browser_error_threshold
  local_dashboard_widgets          = local.dashboard_widgets
  local_deployment_targets         = local.deployment_targets
  local_deploy_responses           = local.deploy_responses
  aws_cloudfront_distribution_main = module.cloudfront.aws_cloudfront_distribution_main
  bucket_names                     = var.bucket_names
  local_log_types                  = local.log_types
  local_log_groups                 = local.log_groups
  local_guardduty_alert_enabled    = local.guardduty_alert_enabled
  local_job_watch_enabled          = local.job_watch_enabled
  local_job_watch_name             = local.job_watch_name
  local_job_workflows              = local.job_workflows
  aws_sqs_queue_job_dlq            = module.sqs.aws_sqs_queue_job_dlq
  local_job_schedules              = local.job_schedules
  aws_sfn_state_machine_jobnet     = module.stepfunctions.aws_sfn_state_machine_jobnet
  local_services                   = local.services
  aws_ecs_service_main             = module.ecs.aws_ecs_service_main
  vpn_id                           = var.vpn_id
  local_utilization_warnings       = local.utilization_warnings
  local_operator_name              = local.operator_name
  enable_operator_control          = var.enable_operator_control
  local_screen_maintenance_enabled = local.screen_maintenance_enabled
  local_screen_maintenance_name    = local.screen_maintenance_name
  local_security_enabled           = local.security_enabled
  aws_synthetics_canary_main       = module.synthetics.aws_synthetics_canary_main
  local_canaries                   = local.canaries
  aws_synthetics_canary_singapore  = module.synthetics.aws_synthetics_canary_singapore
  aws_sns_topic_singapore_canary   = module.sns.aws_sns_topic_singapore_canary
  local_jobs                       = local.jobs
  providers                        = { aws = aws, aws.global = aws.global, aws.singapore = aws.singapore }
}

module "dynamodb" {
  source                  = "../../../modules/dynamodb"
  local_approval_enabled  = local.approval_enabled
  local_approval_name     = local.approval_name
  local_job_watch_enabled = local.job_watch_enabled
  local_job_watch_name    = local.job_watch_name
}

module "ecs" {
  source                                      = "../../../modules/ecs"
  local_name                                  = local.name
  local_work_exec_enabled                     = local.work_exec_enabled
  environment                                 = var.environment
  data_key_arn                                = var.data_key_arn
  ready_aws_cloudwatch_log_group_classified   = module.cloudwatch.ready_aws_cloudwatch_log_group_classified
  local_services                              = local.services
  local_screen_maintenance_enabled            = local.screen_maintenance_enabled
  local_app_log_configuration                 = local.app_log_configuration
  local_router_definitions                    = local.router_definitions
  enable_api_database                         = var.enable_api_database
  checkout                                    = var.checkout
  runtime_db_secret_arns                      = var.runtime_db_secret_arns
  task_role_arns                              = var.task_role_arns
  images                                      = var.images
  endpoints                                   = var.endpoints
  secret_arns                                 = var.secret_arns
  execution_role_arns                         = var.execution_role_arns
  ready_aws_lb_listener_rule_www              = module.alb.ready_aws_lb_listener_rule_www
  ready_aws_lb_listener_rule_admin            = module.alb.ready_aws_lb_listener_rule_admin
  ready_aws_lb_listener_rule_api              = module.alb.ready_aws_lb_listener_rule_api
  ready_aws_lb_listener_rule_webhook          = module.alb.ready_aws_lb_listener_rule_webhook
  ready_aws_iam_role_policy_attachment_deploy = module.iam.ready_aws_iam_role_policy_attachment_deploy
  aws_cloudwatch_metric_alarm_deploy_5xx      = module.cloudwatch.aws_cloudwatch_metric_alarm_deploy_5xx
  aws_cloudwatch_metric_alarm_deploy_slow     = module.cloudwatch.aws_cloudwatch_metric_alarm_deploy_slow
  aws_lb_target_group_main                    = module.alb.aws_lb_target_group_main
  aws_lb_target_group_alternate               = module.alb.aws_lb_target_group_alternate
  aws_lb_listener_rule_www                    = module.alb.aws_lb_listener_rule_www
  aws_lb_listener_rule_api                    = module.alb.aws_lb_listener_rule_api
  aws_iam_role_deploy                         = module.iam.aws_iam_role_deploy
  aws_lb_listener_rule_webhook                = module.alb.aws_lb_listener_rule_webhook
  office_cidrs                                = var.office_cidrs
  config                                      = var.config
  network                                     = var.network
  local_jobs                                  = local.jobs
  bucket_names                                = var.bucket_names
}

module "eventbridge" {
  source                                             = "../../../modules/eventbridge"
  local_guardduty_alert_enabled                      = local.guardduty_alert_enabled
  local_name                                         = local.name
  ready_aws_cloudwatch_log_resource_policy_guardduty = module.cloudwatch.ready_aws_cloudwatch_log_resource_policy_guardduty
  aws_cloudwatch_log_group_guardduty                 = module.cloudwatch.aws_cloudwatch_log_group_guardduty
  local_job_watch_enabled                            = local.job_watch_enabled
  local_job_watch_name                               = local.job_watch_name
  ready_aws_lambda_permission_job_watch              = module.lambda.ready_aws_lambda_permission_job_watch
  aws_lambda_function_job_watch                      = module.lambda.aws_lambda_function_job_watch
  local_security_patterns                            = local.security_patterns
  ready_aws_lambda_permission_security_event         = module.lambda.ready_aws_lambda_permission_security_event
  aws_lambda_function_security_event                 = module.lambda.aws_lambda_function_security_event
}

module "iam" {
  source                                      = "../../../modules/iam-app"
  local_approval_enabled                      = local.approval_enabled
  local_approval_name                         = local.approval_name
  aws_dynamodb_table_approval                 = module.dynamodb.aws_dynamodb_table_approval
  aws_sns_topic_alert                         = module.sns.aws_sns_topic_alert
  aws_kms_key_alert                           = module.kms.aws_kms_key_alert
  aws_cloudwatch_log_group_approval           = module.cloudwatch.aws_cloudwatch_log_group_approval
  aws_lambda_function_approval                = module.lambda.aws_lambda_function_approval
  local_name                                  = local.name
  account_id                                  = var.account_id
  environment                                 = var.environment
  local_job_watch_enabled                     = local.job_watch_enabled
  local_job_watch_name                        = local.job_watch_name
  aws_sfn_state_machine_jobnet                = module.stepfunctions.aws_sfn_state_machine_jobnet
  aws_scheduler_schedule_job                  = module.scheduler.aws_scheduler_schedule_job
  aws_dynamodb_table_job_watch                = module.dynamodb.aws_dynamodb_table_job_watch
  aws_cloudwatch_log_group_job_watch          = module.cloudwatch.aws_cloudwatch_log_group_job_watch
  local_job_schedules                         = local.job_schedules
  local_job_namespace                         = local.job_namespace
  local_job_workflows                         = local.job_workflows
  aws_ecs_cluster_main                        = module.ecs.aws_ecs_cluster_main
  task_role_arns                              = var.task_role_arns
  execution_role_arns                         = var.execution_role_arns
  aws_scheduler_schedule_group_job            = module.scheduler.aws_scheduler_schedule_group_job
  aws_sqs_queue_job_dlq                       = module.sqs.aws_sqs_queue_job_dlq
  local_operator_name                         = local.operator_name
  enable_operator_control                     = var.enable_operator_control
  aws_ecs_service_main                        = module.ecs.aws_ecs_service_main
  aws_lb_listener_rule_maintenance            = module.alb.aws_lb_listener_rule_maintenance
  aws_cloudwatch_log_group_operator_control   = module.cloudwatch.aws_cloudwatch_log_group_operator_control
  aws_scheduler_schedule_group_shutdown       = module.scheduler.aws_scheduler_schedule_group_shutdown
  local_scheduled                             = local.scheduled
  database_cluster_identifier                 = var.database_cluster_identifier
  local_screen_maintenance_enabled            = local.screen_maintenance_enabled
  local_screen_maintenance_name               = local.screen_maintenance_name
  aws_cloudwatch_log_group_screen_maintenance = module.cloudwatch.aws_cloudwatch_log_group_screen_maintenance
  screen_maintenance_secret_arn               = var.screen_maintenance_secret_arn
  data_key_arn                                = var.data_key_arn
  local_security_enabled                      = local.security_enabled
  aws_cloudfront_distribution_main            = module.cloudfront.aws_cloudfront_distribution_main
  aws_cloudwatch_log_group_security_event     = module.cloudwatch.aws_cloudwatch_log_group_security_event
  local_canaries                              = local.canaries
  bucket_names                                = var.bucket_names
  local_singapore_canaries                    = local.singapore_canaries
  aws_s3_bucket_singapore_canary              = module.s3.aws_s3_bucket_singapore_canary
  aws_kms_key_singapore_canary                = module.kms.aws_kms_key_singapore_canary
}

module "kms" {
  source                  = "../../../modules/kms-app"
  local_name              = local.name
  account_id              = var.account_id
  environment             = var.environment
  local_singapore_enabled = local.singapore_enabled
  providers               = { aws = aws, aws.global = aws.global, aws.singapore = aws.singapore }
}

module "lambda" {
  source                                       = "../../../modules/lambda"
  local_approval_enabled                       = local.approval_enabled
  ready_aws_iam_role_policy_approval           = module.iam.ready_aws_iam_role_policy_approval
  aws_iam_role_approval                        = module.iam.aws_iam_role_approval
  aws_dynamodb_table_approval                  = module.dynamodb.aws_dynamodb_table_approval
  aws_sns_topic_alert                          = module.sns.aws_sns_topic_alert
  local_approval_name                          = local.approval_name
  aws_apigatewayv2_route_approval              = module.api_gateway.aws_apigatewayv2_route_approval
  aws_apigatewayv2_api_approval                = module.api_gateway.aws_apigatewayv2_api_approval
  local_job_watch_enabled                      = local.job_watch_enabled
  ready_aws_iam_role_policy_job_watch          = module.iam.ready_aws_iam_role_policy_job_watch
  aws_iam_role_job_watch                       = module.iam.aws_iam_role_job_watch
  aws_dynamodb_table_job_watch                 = module.dynamodb.aws_dynamodb_table_job_watch
  aws_scheduler_schedule_job                   = module.scheduler.aws_scheduler_schedule_job
  aws_sfn_state_machine_jobnet                 = module.stepfunctions.aws_sfn_state_machine_jobnet
  local_job_watch_name                         = local.job_watch_name
  local_job_namespace                          = local.job_namespace
  local_job_schedules                          = local.job_schedules
  test_job_deadlines                           = var.test_job_deadlines
  environment                                  = var.environment
  aws_cloudwatch_event_rule_job_watch          = module.eventbridge.aws_cloudwatch_event_rule_job_watch
  enable_operator_control                      = var.enable_operator_control
  ready_aws_iam_role_policy_operator_control   = module.iam.ready_aws_iam_role_policy_operator_control
  aws_iam_role_operator_control                = module.iam.aws_iam_role_operator_control
  aws_ecs_cluster_main                         = module.ecs.aws_ecs_cluster_main
  aws_scheduler_schedule_group_job             = module.scheduler.aws_scheduler_schedule_group_job
  aws_iam_role_job_scheduler                   = module.iam.aws_iam_role_job_scheduler
  aws_lb_listener_rule_maintenance             = module.alb.aws_lb_listener_rule_maintenance
  local_operator_name                          = local.operator_name
  local_services                               = local.services
  hosts                                        = var.hosts
  config                                       = var.config
  local_screen_maintenance_enabled             = local.screen_maintenance_enabled
  ready_aws_iam_role_policy_screen_maintenance = module.iam.ready_aws_iam_role_policy_screen_maintenance
  aws_iam_role_screen_maintenance              = module.iam.aws_iam_role_screen_maintenance
  aws_security_group_screen_maintenance        = module.security_group.aws_security_group_screen_maintenance
  local_screen_maintenance_name                = local.screen_maintenance_name
  screen_maintenance_secret_arn                = var.screen_maintenance_secret_arn
  endpoints                                    = var.endpoints
  account_id                                   = var.account_id
  network                                      = var.network
  local_security_enabled                       = local.security_enabled
  ready_aws_iam_role_policy_security_event     = module.iam.ready_aws_iam_role_policy_security_event
  aws_iam_role_security_event                  = module.iam.aws_iam_role_security_event
  aws_cloudfront_distribution_main             = module.cloudfront.aws_cloudfront_distribution_main
  local_name                                   = local.name
  bucket_names                                 = var.bucket_names
  aws_cloudwatch_event_rule_security_event     = module.eventbridge.aws_cloudwatch_event_rule_security_event
}

module "route53" {
  source                           = "../../../modules/route53"
  aws_acm_certificate_alb          = module.acm.aws_acm_certificate_alb
  hosts                            = var.hosts
  public_zone_id                   = var.public_zone_id
  network                          = var.network
  aws_lb_main                      = module.alb.aws_lb_main
  aws_cloudfront_distribution_main = module.cloudfront.aws_cloudfront_distribution_main
  publish_dns                      = var.publish_dns
}

module "s3" {
  source                       = "../../../modules/s3-app"
  local_singapore_enabled      = local.singapore_enabled
  account_id                   = var.account_id
  aws_kms_key_singapore_canary = module.kms.aws_kms_key_singapore_canary
  providers                    = { aws = aws, aws.singapore = aws.singapore }
}

module "scheduler" {
  source                                  = "../../../modules/scheduler"
  local_job_schedules                     = local.job_schedules
  local_name                              = local.name
  ready_aws_iam_role_policy_job_scheduler = module.iam.ready_aws_iam_role_policy_job_scheduler
  aws_sfn_state_machine_jobnet            = module.stepfunctions.aws_sfn_state_machine_jobnet
  aws_iam_role_job_scheduler              = module.iam.aws_iam_role_job_scheduler
  aws_sqs_queue_job_dlq                   = module.sqs.aws_sqs_queue_job_dlq
  enable_job_schedules                    = var.enable_job_schedules
  environment                             = var.environment
  local_scheduled                         = local.scheduled
  ready_aws_iam_role_policy_scheduler     = module.iam.ready_aws_iam_role_policy_scheduler
  aws_iam_role_scheduler                  = module.iam.aws_iam_role_scheduler
  local_schedules                         = local.schedules
  enable_shutdown_schedule                = var.enable_shutdown_schedule
}

module "security_group" {
  source                           = "../../../modules/security-group-app"
  local_screen_maintenance_enabled = local.screen_maintenance_enabled
  local_screen_maintenance_name    = local.screen_maintenance_name
  network                          = var.network
}

module "sns" {
  source                       = "../../../modules/sns"
  aws_kms_key_edge_alert       = module.kms.aws_kms_key_edge_alert
  local_name                   = local.name
  environment                  = var.environment
  alert_emails                 = var.alert_emails
  account_id                   = var.account_id
  aws_kms_key_alert            = module.kms.aws_kms_key_alert
  aws_kms_key_singapore_canary = module.kms.aws_kms_key_singapore_canary
  local_singapore_enabled      = local.singapore_enabled
  local_singapore_topic        = local.singapore_topic
  providers                    = { aws = aws, aws.global = aws.global, aws.singapore = aws.singapore }
}

module "sqs" {
  source              = "../../../modules/sqs"
  local_job_schedules = local.job_schedules
  local_name          = local.name
}

module "stepfunctions" {
  source                                      = "../../../modules/stepfunctions"
  ready_aws_iam_role_policy_workflow          = module.iam.ready_aws_iam_role_policy_workflow
  ready_aws_iam_role_policy_workflow_approval = module.iam.ready_aws_iam_role_policy_workflow_approval
  aws_iam_role_workflow                       = module.iam.aws_iam_role_workflow
  aws_ecs_cluster_main                        = module.ecs.aws_ecs_cluster_main
  aws_ecs_task_definition_job                 = module.ecs.aws_ecs_task_definition_job
  aws_sns_topic_alert                         = module.sns.aws_sns_topic_alert
  aws_lambda_function_approval                = module.lambda.aws_lambda_function_approval
  aws_cloudwatch_log_group_workflow           = module.cloudwatch.aws_cloudwatch_log_group_workflow
  local_job_workflows                         = local.job_workflows
  local_approval_enabled                      = local.approval_enabled
  local_approval_name                         = local.approval_name
  network                                     = var.network
  account_id                                  = var.account_id
  environment                                 = var.environment
}

module "synthetics" {
  source                                                                    = "../../../modules/synthetics"
  local_canaries                                                            = local.canaries
  ready_aws_iam_role_policy_synthetics                                      = module.iam.ready_aws_iam_role_policy_synthetics
  ready_aws_route53_record_private                                          = module.route53.ready_aws_route53_record_private
  aws_iam_role_synthetics                                                   = module.iam.aws_iam_role_synthetics
  synthetics                                                                = var.synthetics
  network                                                                   = var.network
  bucket_names                                                              = var.bucket_names
  environment                                                               = var.environment
  ready_aws_iam_role_policy_singapore_canary                                = module.iam.ready_aws_iam_role_policy_singapore_canary
  ready_aws_s3_bucket_public_access_block_singapore_canary                  = module.s3.ready_aws_s3_bucket_public_access_block_singapore_canary
  ready_aws_s3_bucket_server_side_encryption_configuration_singapore_canary = module.s3.ready_aws_s3_bucket_server_side_encryption_configuration_singapore_canary
  ready_aws_s3_bucket_policy_singapore_canary                               = module.s3.ready_aws_s3_bucket_policy_singapore_canary
  aws_s3_bucket_singapore_canary                                            = module.s3.aws_s3_bucket_singapore_canary
  aws_iam_role_singapore_canary                                             = module.iam.aws_iam_role_singapore_canary
  local_singapore_canaries                                                  = local.singapore_canaries
  providers                                                                 = { aws = aws, aws.singapore = aws.singapore }
}

module "waf" {
  source                       = "../../../modules/waf"
  local_name                   = local.name
  viewer_cidrs                 = var.viewer_cidrs
  environment                  = var.environment
  webhook_cidrs                = var.webhook_cidrs
  waf_block                    = var.waf_block
  aws_cloudwatch_log_group_waf = module.cloudwatch.aws_cloudwatch_log_group_waf
  enable_edge_s3_logs          = var.enable_edge_s3_logs
  bucket_names                 = var.bucket_names
  providers                    = { aws = aws, aws.global = aws.global }
}
