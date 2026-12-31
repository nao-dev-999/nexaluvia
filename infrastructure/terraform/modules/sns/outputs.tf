output "aws_sns_topic_alert" {
  value = { arn = aws_sns_topic.alert.arn }
}

output "aws_sns_topic_edge_alert" {
  value = [for v in aws_sns_topic.edge_alert : { arn = v.arn }]
}

output "aws_sns_topic_high" {
  value = [for v in aws_sns_topic.high : { arn = v.arn }]
}

output "aws_sns_topic_singapore_canary" {
  value = [for v in aws_sns_topic.singapore_canary : { arn = v.arn }]
}
