output "aws_rds_cluster_main" {
  value = { arn = aws_rds_cluster.main.arn, endpoint = aws_rds_cluster.main.endpoint, reader_endpoint = aws_rds_cluster.main.reader_endpoint }
}

output "aws_rds_cluster_instance_main" {
  value = [for v in aws_rds_cluster_instance.main : { identifier = v.identifier }]
}
