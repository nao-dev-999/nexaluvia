resource "aws_acm_certificate" "alb" {
  domain_name               = var.hosts["www"]
  subject_alternative_names = [var.hosts["admin"], var.hosts["api"]]
  validation_method         = "DNS"
  lifecycle { create_before_destroy = true }
}

resource "aws_acm_certificate" "edge" {
  provider          = aws.global
  domain_name       = var.hosts["www"]
  validation_method = "DNS"
  lifecycle { create_before_destroy = true }
}
# ACM reuses its DNS token for the same account and domain across regions.

resource "aws_acm_certificate_validation" "alb" {
  certificate_arn         = aws_acm_certificate.alb.arn
  validation_record_fqdns = [for r in var.aws_route53_record_acm : r.fqdn]
}

resource "aws_acm_certificate_validation" "edge" {
  provider                = aws.global
  certificate_arn         = aws_acm_certificate.edge.arn
  validation_record_fqdns = [var.aws_route53_record_acm["www"].fqdn]
}
