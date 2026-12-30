resource "aws_route53_record" "acm" {
  for_each = var.hosts
  zone_id  = var.public_zone_id
  name     = one([for d in var.aws_acm_certificate_alb.domain_validation_options : d.resource_record_name if d.domain_name == each.value])
  type     = one([for d in var.aws_acm_certificate_alb.domain_validation_options : d.resource_record_type if d.domain_name == each.value])
  records  = [one([for d in var.aws_acm_certificate_alb.domain_validation_options : d.resource_record_value if d.domain_name == each.value])]
  ttl      = 60
}

resource "aws_route53_zone" "private" {
  for_each = { for k in ["admin", "api"] : k => var.hosts[k] }
  name     = each.value
  vpc { vpc_id = var.network.vpc_id }
}

resource "aws_route53_record" "private" {
  for_each = aws_route53_zone.private
  zone_id  = each.value.zone_id
  name     = each.value.name
  type     = "A"
  alias {
    name                   = var.aws_lb_main.dns_name
    zone_id                = var.aws_lb_main.zone_id
    evaluate_target_health = true
  }
}

resource "aws_route53_record" "www" {
  count   = var.publish_dns ? 1 : 0
  zone_id = var.public_zone_id
  name    = var.hosts["www"]
  type    = "A"
  alias {
    name                   = var.aws_cloudfront_distribution_main.domain_name
    zone_id                = var.aws_cloudfront_distribution_main.hosted_zone_id
    evaluate_target_health = false
  }
}
