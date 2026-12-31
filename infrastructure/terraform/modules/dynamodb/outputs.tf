output "aws_dynamodb_table_approval" {
  value = [for v in aws_dynamodb_table.approval : { arn = v.arn, name = v.name }]
}

output "aws_dynamodb_table_job_watch" {
  value = [for v in aws_dynamodb_table.job_watch : { arn = v.arn, name = v.name }]
}
