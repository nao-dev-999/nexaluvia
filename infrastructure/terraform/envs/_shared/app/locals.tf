locals {
  approval_enabled = var.enable_accounting_approval && contains(local.job_workflows, "90")
  approval_name    = "${local.name}-accounting-approval"
}

locals {
  availability_groups = var.environment == "dev" ? {} : { for k, g in module.alb.aws_lb_target_group_main : k => g.arn_suffix }
  active_services     = var.environment == "dev" ? {} : local.services
}

locals {
  business_enabled = var.enable_business_metrics && var.environment != "dev"
  business_metrics = merge({
    OldestPendingMailAge          = { service = "batch", type = "app", threshold = 1800, stat = "Maximum", period = 300, missing = "missing", value = "$.value" }
    ConcurrencyLimitExceededCount = { service = "api", type = "app", threshold = 1, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    PaymentApiErrorCount          = { service = "api", type = "external", threshold = 5, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    OtherExternalApiErrorCount    = { service = "api", type = "external", threshold = 5, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    ExternalApiTimeoutCount       = { service = "api", type = "external", threshold = 10, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    DbPoolUsagePercent            = { service = "api", type = "db", threshold = 80, stat = "Maximum", period = 300, missing = "missing", value = "$.value" }
    DbPoolWaitingCount            = { service = "api", type = "db", threshold = 1, stat = "Maximum", period = 60, missing = "missing", value = "$.value" }
    DbLockWaitingCount            = { service = "api", type = "db", threshold = 10, stat = "Maximum", period = 60, missing = "missing", value = "$.value" }
    DbTransactionAge              = { service = "api", type = "db", threshold = 1000000000, stat = "Maximum", period = 300, missing = "missing", value = "$.value" }
    ExpectedFileLateCount         = { service = "batch", type = "app", threshold = 1, stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    AdmissionControlStartedCount  = { service = "www", type = "app", threshold = 1, stat = "Sum", period = 60, missing = "notBreaching", value = "1" }
    AuthorizationFailureCount     = { service = "api", type = "external", threshold = 0, stat = "Sum", period = 600, missing = "notBreaching", value = "1" }
    AuthorizationAttemptCount     = { service = "api", type = "external", threshold = 0, stat = "Sum", period = 600, missing = "notBreaching", value = "1" }
    LoginFailureCount             = { service = "api", type = "app", threshold = coalesce(var.login_failure_threshold, 0), stat = "Sum", period = 300, missing = "notBreaching", value = "1" }
    }, var.environment != "stg" ? {
    OrderCount = { service = "api", type = "app", threshold = 0, stat = "Sum", period = 1800, missing = "breaching", value = "1" }
  } : {})
  business_filters = { for k, v in local.business_metrics : k => v if local.business_enabled && contains(keys(module.cloudwatch.aws_cloudwatch_log_group_classified), "${v.service}/${v.type}") }
  app_errors       = local.business_enabled ? { for k, v in module.cloudwatch.aws_cloudwatch_log_group_classified : split("/", k)[0] => v if endswith(k, "/app") && contains(["www", "admin", "api", "batch"], split("/", k)[0]) } : {}
}
# Contract: logger emits JSON {"logType":"app|external|db", "metric":"...", "value":number}.
# Disabled until application producers and synthetic test events match the contract.

locals {
  service_widgets = [
    { title = "注文件数", metrics = [[local.job_namespace, "OrderCount"]], stat = "Sum" },
    { title = "ALB 5xx", metrics = [["AWS/ApplicationELB", "HTTPCode_Target_5XX_Count", "LoadBalancer", module.alb.aws_lb_main.arn_suffix], ["AWS/ApplicationELB", "HTTPCode_ELB_5XX_Count", "LoadBalancer", module.alb.aws_lb_main.arn_suffix]], stat = "Sum" },
    { title = "応答時間 p95", metrics = [["AWS/ApplicationELB", "TargetResponseTime", "LoadBalancer", module.alb.aws_lb_main.arn_suffix]], stat = "p95" },
    { title = "ECS稼働台数", metrics = [for k in keys(local.services) : ["ECS/ContainerInsights", "RunningTaskCount", "ClusterName", local.name, "ServiceName", k]], stat = "Minimum" },
    { title = "外部APIエラー", metrics = [for k in ["PaymentApiErrorCount", "OtherExternalApiErrorCount", "ExternalApiTimeoutCount"] : [local.job_namespace, k]], stat = "Sum" }
  ]
  data_widgets = [
    { title = "Aurora CPU", metrics = [["AWS/RDS", "CPUUtilization", "DBClusterIdentifier", var.database_cluster_identifier]], stat = "Maximum" },
    { title = "Aurora connections", metrics = [["AWS/RDS", "DatabaseConnections", "DBClusterIdentifier", var.database_cluster_identifier]], stat = "Maximum" },
    { title = "Valkey CPU", metrics = [["AWS/ElastiCache", "EngineCPUUtilization", "ReplicationGroupId", local.name]], stat = "Maximum" },
    { title = "OpenSearch CPU", metrics = [["AWS/ES", "CPUUtilization", "DomainName", local.name, "ClientId", var.account_id]], stat = "Maximum" },
    { title = "OpenSearch storage", metrics = [["AWS/ES", "FreeStorageSpace", "DomainName", local.name, "ClientId", var.account_id]], stat = "Minimum" }
  ]
  job_widgets = concat([
    { title = "期限警告・超過", metrics = [[local.job_namespace, "JobDeadlineWarningCount"], [local.job_namespace, "JobDeadlineExceededCount"]], stat = "Sum" }
    ], length(local.job_workflows) > 0 ? [
    { title = "ジョブ異常終了", metrics = [for v in module.stepfunctions.aws_sfn_state_machine_jobnet : ["AWS/States", "ExecutionsFailed", "StateMachineArn", v.arn]], stat = "Sum" },
    { title = "実行時間", metrics = [for v in module.stepfunctions.aws_sfn_state_machine_jobnet : ["AWS/States", "ExecutionTime", "StateMachineArn", v.arn]], stat = "Maximum" }
  ] : [])
  dashboard_widgets = { service = local.service_widgets, data = local.data_widgets, job = local.job_widgets }
}

locals {
  deployment_targets = { for k, groups in {
    www   = [module.alb.aws_lb_target_group_main["www"].arn_suffix, try(module.alb.aws_lb_target_group_alternate["www"].arn_suffix, "")]
    admin = [module.alb.aws_lb_target_group_main["admin"].arn_suffix]
    api = [
      module.alb.aws_lb_target_group_main["api"].arn_suffix, try(module.alb.aws_lb_target_group_alternate["api"].arn_suffix, ""),
      module.alb.aws_lb_target_group_main["webhook"].arn_suffix, try(module.alb.aws_lb_target_group_alternate["webhook"].arn_suffix, "")
    ]
  } : k => groups if var.environment != "dev" }
  deploy_responses = { for k, groups in local.deployment_targets : k => flatten([
    for i, g in groups : [for code in ["RequestCount", "HTTPCode_Target_5XX_Count"] : {
      id = "m${i}_${code == "RequestCount" ? "req" : "err"}", group = g, code = code
    }]
  ]) }
}

locals {
  log_types        = { www = ["access", "app"], admin = ["access", "app"], api = ["access", "app", "external", "db"], batch = ["app", "external", "db"], migration = ["app"], work = ["app"] }
  firelens_enabled = contains(keys(var.images), "log-router")
  log_groups = merge(
    { for k, v in module.cloudwatch.aws_cloudwatch_log_group_main : k => v.name },
    { for k, v in module.cloudwatch.aws_cloudwatch_log_group_job : k => v.name }
  )
  # The AWS for Fluent Bit ARM64 image is supplied by digest through the release flow.
  router_definitions = { for k, group in local.log_groups : k => [{
    name              = "log-router"
    image             = lookup(var.images, "log-router", "")
    user              = "1001"
    essential         = true
    memoryReservation = 64
    environment       = [{ name = "NEXALUVIA_LOG_TYPES", value = "^(${join("|", local.log_types[k])})$" }]
    firelensConfiguration = {
      type = "fluentbit"
      options = {
        "enable-ecs-log-metadata" = "true"
        "config-file-type"        = "file"
        "config-file-value"       = "/fluent-bit/etc/nexaluvia.conf"
      }
    }
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = group
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "router"
      }
    }
  }] if local.firelens_enabled }
  app_log_configuration = { for k, group in local.log_groups : k => (
    local.firelens_enabled ? {
      logDriver = "awsfirelens"
      options = tomap({
        Name                    = "cloudwatch_logs"
        region                  = "ap-northeast-1"
        log_group_name          = "/ec/${var.environment}/${k}/app"
        log_group_template      = "/ec/${var.environment}/${k}/$logType"
        log-driver-buffer-limit = "4096"
        log_stream_prefix       = "app-"
        auto_create_group       = "false"
      })
      } : {
      logDriver = "awslogs"
      options = tomap({
        "awslogs-group"         = "/ec/${var.environment}/${k}/app"
        "awslogs-region"        = "ap-northeast-1"
        "awslogs-stream-prefix" = "ecs"
      })
    }
  ) }
}

locals {
  guardduty_alert_enabled = var.enable_guardduty_alerts && contains(["dev", "prod"], var.environment)
}

locals {
  job_watch_enabled = var.enable_job_watch && var.enable_job_schedules && length(local.job_schedules) > 0
  job_watch_name    = "${var.environment}-job-watch"
  job_namespace     = "Nexaluvia/${title(var.environment)}"
}

locals {
  job_cron      = jsondecode(file("${path.module}/../../../modules/stepfunctions/jobs/schedules.json"))
  job_workflows = contains(keys(local.jobs), "batch") ? toset(concat(keys(local.job_cron), ["90"])) : toset([])
  job_schedules = var.environment == "dev" || !contains(keys(local.jobs), "batch") ? {} : (
    var.environment == "test" ? var.test_job_cron : local.job_cron
  )
}

locals {
  name = "ec-${var.environment}"
  services = {
    www   = { port = 3000, cpu = var.config.www_cpu, memory = var.config.www_cpu * 2, health = "/health" }
    admin = { port = 3000, cpu = var.config.www_cpu, memory = var.config.www_cpu * 2, health = "/health" }
    api   = { port = 8080, cpu = var.config.api_cpu, memory = var.config.api_cpu * 2, health = "/health" }
  }
}

locals {
  high_topic_arn = var.environment == "prod" ? module.sns.aws_sns_topic_high[0].arn : module.sns.aws_sns_topic_alert.arn
}

locals {
  utilization_warnings = { for entry in flatten([for service in keys(local.active_services) : [for metric in ["CPU", "Memory"] : { service = service, metric = metric }]]) : "${entry.service}-${lower(entry.metric)}" => entry }
}

locals {
  operator_name = "${local.name}-operator-control"
}

locals {
  scheduled = var.config.shutdown
  schedules = merge(
    { for key, svc in local.services : "${key}-start" => { cron = "cron(15 8 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:ecs:updateService", input = jsonencode({ Cluster = module.ecs.aws_ecs_cluster_main.name, Service = key, DesiredCount = var.config.task_count }) } },
    { for key, svc in local.services : "${key}-stop" => { cron = "cron(0 22 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:ecs:updateService", input = jsonencode({ Cluster = module.ecs.aws_ecs_cluster_main.name, Service = key, DesiredCount = 0 }) } },
    {
      db-start = { cron = "cron(0 8 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:rds:startDBCluster", input = jsonencode({ DbClusterIdentifier = var.database_cluster_identifier }) }
      db-stop  = { cron = "cron(15 22 * * ? *)", arn = "arn:aws:scheduler:::aws-sdk:rds:stopDBCluster", input = jsonencode({ DbClusterIdentifier = var.database_cluster_identifier }) }
    }
  )
}

locals {
  screen_maintenance_enabled = var.screen_maintenance_secret_arn != null
  screen_maintenance_name    = "${local.name}-screen-maintenance"
}

locals {
  security_enabled = var.enable_security_events && var.environment != "dev"
  security_patterns = { for k, pattern in {
    malware = jsonencode({
      source        = ["aws.guardduty"]
      "detail-type" = ["GuardDuty Malware Protection Object Scan Result"]
      detail = {
        s3ObjectDetails   = { bucketName = [var.bucket_names["images"], var.bucket_names["files"]] }
        scanResultDetails = { scanResultStatus = [{ "anything-but" = "NO_THREATS_FOUND" }] }
      }
    })
    config = jsonencode({
      source        = ["aws.config"]
      "detail-type" = ["Config Rules Compliance Change"]
      detail        = { newEvaluationResult = { complianceType = ["NON_COMPLIANT"] } }
    })
    rotation = jsonencode({
      source        = ["aws.secretsmanager"]
      "detail-type" = ["AWS Service Event via CloudTrail"]
      detail        = { eventSource = ["secretsmanager.amazonaws.com"], eventName = ["RotationFailed"] }
    })
    emergency = jsonencode({
      source        = [{ prefix = "aws." }]
      "detail-type" = ["AWS API Call via CloudTrail", "AWS Console Sign In via CloudTrail"]
      detail        = { userIdentity = { userName = ["ec-emergency"] } }
    })
  } : k => pattern if local.security_enabled && (k == "malware" || var.environment == "prod") }
}

locals {
  canaries = var.synthetics.enabled && contains(["test", "prod"], var.environment) ? {
    top         = { url = "https://${var.hosts["www"]}/", text = var.synthetics.top_text, private = false, minutes = 1 }
    product     = { url = "https://${var.hosts["www"]}${var.synthetics.product_path}", text = var.synthetics.product_text, private = false, minutes = 1 }
    admin-login = { url = "https://${var.hosts["admin"]}/login", text = var.synthetics.admin_text, private = true, minutes = 5 }
  } : {}
}

locals {
  singapore_canaries = var.environment == "prod" && var.synthetics.singapore_enabled ? { for k, v in local.canaries : k => v if !v.private } : {}
  singapore_enabled  = length(local.singapore_canaries) > 0
  singapore_topic    = "arn:aws:sns:ap-southeast-1:${var.account_id}:${local.name}-canary-high"
}

locals {
  # Task images are optional until the build/release workflow supplies digest-pinned images.
  jobs = { for k in ["batch", "migration", "work"] : k => var.images[k] if contains(keys(var.images), k) }
}

locals {
  work_exec_enabled = var.enable_work_exec && var.environment == "prod" && contains(keys(local.jobs), "work")
}
