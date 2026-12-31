output "alb_arn" { value = module.app.alb_arn }

output "alb_dns_name" { value = module.app.alb_dns_name }

output "cluster_name" { value = module.app.cluster_name }

output "distribution_arn" { value = module.app.distribution_arn }

output "distribution_id" { value = module.app.distribution_id }

output "job_task_definition_arns" { value = module.app.job_task_definition_arns }

output "alert_topic_arn" { value = module.app.alert_topic_arn }

output "jobnet_arns" { value = module.app.jobnet_arns }

output "accounting_approval" { value = module.app.accounting_approval }

output "operator_control_arn" { value = module.app.operator_control_arn }

output "work_exec" { value = module.app.work_exec }

output "alert_high_topic_arn" { value = module.app.alert_high_topic_arn }

output "release_context" { value = module.app.release_context }

output "screen_maintenance_arn" { value = module.app.screen_maintenance_arn }
