output "aws_kms_key_alert" {
  value = { arn = aws_kms_key.alert.arn }
}

output "aws_kms_key_edge_alert" {
  value = [for v in aws_kms_key.edge_alert : { arn = v.arn }]
}

output "aws_kms_key_singapore_canary" {
  value = [for v in aws_kms_key.singapore_canary : { arn = v.arn }]
}
