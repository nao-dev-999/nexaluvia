output "aws_scheduler_schedule_job" {
  value = { for k, v in aws_scheduler_schedule.job : k => { arn = v.arn, group_name = v.group_name, name = v.name, schedule_expression = v.schedule_expression } }
}

output "aws_scheduler_schedule_group_job" {
  value = [for v in aws_scheduler_schedule_group.job : { arn = v.arn, name = v.name }]
}

output "aws_scheduler_schedule_group_shutdown" {
  value = [for v in aws_scheduler_schedule_group.shutdown : { arn = v.arn }]
}
