output "aws_ecs_cluster_main" {
  value = { arn = aws_ecs_cluster.main.arn, name = aws_ecs_cluster.main.name }
}

output "aws_ecs_service_main" {
  value = { for k, v in aws_ecs_service.main : k => { id = v.id, name = v.name } }
}

output "aws_ecs_task_definition_job" {
  value = { for k, v in aws_ecs_task_definition.job : k => { arn = v.arn } }
}

output "aws_ecs_task_definition_main" {
  value = { for k, v in aws_ecs_task_definition.main : k => { arn = v.arn } }
}
