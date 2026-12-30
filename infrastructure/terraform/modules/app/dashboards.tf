locals {
  service_widgets = [
    { title = "注文件数", metrics = [[local.job_namespace, "OrderCount"]], stat = "Sum" },
    { title = "ALB 5xx", metrics = [["AWS/ApplicationELB", "HTTPCode_Target_5XX_Count", "LoadBalancer", aws_lb.main.arn_suffix], ["AWS/ApplicationELB", "HTTPCode_ELB_5XX_Count", "LoadBalancer", aws_lb.main.arn_suffix]], stat = "Sum" },
    { title = "応答時間 p95", metrics = [["AWS/ApplicationELB", "TargetResponseTime", "LoadBalancer", aws_lb.main.arn_suffix]], stat = "p95" },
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
    { title = "ジョブ異常終了", metrics = [for v in aws_sfn_state_machine.jobnet : ["AWS/States", "ExecutionsFailed", "StateMachineArn", v.arn]], stat = "Sum" },
    { title = "実行時間", metrics = [for v in aws_sfn_state_machine.jobnet : ["AWS/States", "ExecutionTime", "StateMachineArn", v.arn]], stat = "Maximum" }
  ] : [])
  dashboard_widgets = { service = local.service_widgets, data = local.data_widgets, job = local.job_widgets }
}
resource "aws_cloudwatch_dashboard" "main" {
  for_each       = var.environment == "prod" ? local.dashboard_widgets : {}
  dashboard_name = "${var.environment}-${each.key}"
  dashboard_body = jsonencode({
    widgets = [for i, widget in each.value : {
      type   = "metric"
      x      = 12 * (i % 2)
      y      = 6 * floor(i / 2)
      width  = 12
      height = 6
      properties = {
        title   = widget.title
        metrics = widget.metrics
        stat    = widget.stat
        period  = 300
        region  = "ap-northeast-1"
        view    = "timeSeries"
      }
    }]
  })
}
