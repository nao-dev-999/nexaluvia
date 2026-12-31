output "aws_route53_record_acm" {
  value = { for k, v in aws_route53_record.acm : k => { fqdn = v.fqdn } }
}

output "ready_aws_route53_record_private" {
  value      = [for v in aws_route53_record.private : v.id]
  depends_on = [aws_route53_record.private]
}
