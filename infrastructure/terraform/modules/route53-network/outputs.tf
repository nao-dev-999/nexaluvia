output "aws_route53_resolver_endpoint_dns" {
  value = { for k, v in aws_route53_resolver_endpoint.dns : k => { ip_address = v.ip_address } }
}
