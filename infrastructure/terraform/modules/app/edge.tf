terraform {
  required_providers {
    aws = {
      source                = "hashicorp/aws"
      configuration_aliases = [aws.global, aws.singapore]
    }
  }
}
variable "public_zone_id" { type = string }
variable "publish_dns" {
  type    = bool
  default = false
}
variable "account_id" { type = string }
variable "bucket_names" { type = map(string) }
variable "viewer_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.viewer_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify approved public IPv4 addresses."
  }
}
variable "webhook_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.webhook_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify payment provider IPv4 addresses only."
  }
}
variable "waf_block" {
  type    = bool
  default = false
}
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
resource "aws_route53_record" "acm" {
  for_each = var.hosts
  zone_id  = var.public_zone_id
  name     = one([for d in aws_acm_certificate.alb.domain_validation_options : d.resource_record_name if d.domain_name == each.value])
  type     = one([for d in aws_acm_certificate.alb.domain_validation_options : d.resource_record_type if d.domain_name == each.value])
  records  = [one([for d in aws_acm_certificate.alb.domain_validation_options : d.resource_record_value if d.domain_name == each.value])]
  ttl      = 60
}
resource "aws_acm_certificate_validation" "alb" {
  certificate_arn         = aws_acm_certificate.alb.arn
  validation_record_fqdns = [for r in aws_route53_record.acm : r.fqdn]
}
resource "aws_acm_certificate_validation" "edge" {
  provider                = aws.global
  certificate_arn         = aws_acm_certificate.edge.arn
  validation_record_fqdns = [aws_route53_record.acm["www"].fqdn]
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
    name                   = aws_lb.main.dns_name
    zone_id                = aws_lb.main.zone_id
    evaluate_target_health = true
  }
}
resource "aws_cloudfront_vpc_origin" "alb" {
  vpc_origin_endpoint_config {
    name                   = local.name
    arn                    = aws_lb.main.arn
    http_port              = 80
    https_port             = 443
    origin_protocol_policy = "https-only"
    origin_ssl_protocols {
      items    = ["TLSv1.2"]
      quantity = 1
    }
  }
  depends_on = [aws_lb_listener.main]
}
resource "aws_cloudfront_origin_access_control" "s3" {
  name                              = local.name
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}
resource "aws_cloudfront_origin_request_policy" "dynamic" {
  name = "${local.name}-dynamic"
  cookies_config { cookie_behavior = "all" }
  query_strings_config { query_string_behavior = "all" }
  headers_config {
    header_behavior = "allViewerAndWhitelistCloudFront"
    headers { items = ["CloudFront-Viewer-Address"] }
  }
}
resource "aws_cloudfront_function" "images" {
  name    = "${local.name}-images"
  runtime = "cloudfront-js-2.0"
  publish = true
  code    = "function handler(event) { var req = event.request; req.uri = req.uri.substring(7); return req; }"
}
data "aws_cloudfront_cache_policy" "disabled" { name = "Managed-CachingDisabled" }
resource "aws_cloudfront_cache_policy" "static" {
  name        = "${local.name}-static"
  min_ttl     = 0
  default_ttl = 31536000
  max_ttl     = 31536000
  parameters_in_cache_key_and_forwarded_to_origin {
    cookies_config { cookie_behavior = "none" }
    headers_config { header_behavior = "none" }
    query_strings_config { query_string_behavior = "none" }
    enable_accept_encoding_gzip   = true
    enable_accept_encoding_brotli = true
  }
}
resource "aws_cloudfront_distribution" "main" {
  enabled         = true
  is_ipv6_enabled = false
  aliases         = [var.hosts["www"]]
  web_acl_id      = aws_wafv2_web_acl.main.arn
  origin {
    domain_name = aws_lb.main.dns_name
    origin_id   = "alb"
    vpc_origin_config {
      vpc_origin_id            = aws_cloudfront_vpc_origin.alb.id
      origin_read_timeout      = 30
      origin_keepalive_timeout = 5
    }
  }
  dynamic "origin" {
    for_each = toset(["images", "static"])
    content {
      domain_name              = "${var.bucket_names[origin.key]}.s3.ap-northeast-1.amazonaws.com"
      origin_id                = origin.key
      origin_access_control_id = aws_cloudfront_origin_access_control.s3.id
      origin_path              = origin.key == "static" ? "/www" : null
    }
  }
  default_cache_behavior {
    target_origin_id         = "alb"
    viewer_protocol_policy   = "redirect-to-https"
    allowed_methods          = ["GET", "HEAD", "OPTIONS", "PUT", "POST", "PATCH", "DELETE"]
    cached_methods           = ["GET", "HEAD"]
    cache_policy_id          = data.aws_cloudfront_cache_policy.disabled.id
    origin_request_policy_id = aws_cloudfront_origin_request_policy.dynamic.id
    compress                 = true
  }
  ordered_cache_behavior {
    path_pattern           = "/_next/static/*"
    target_origin_id       = "static"
    viewer_protocol_policy = "redirect-to-https"
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    cache_policy_id        = aws_cloudfront_cache_policy.static.id
    compress               = true
  }
  ordered_cache_behavior {
    path_pattern           = "/images/*"
    target_origin_id       = "images"
    viewer_protocol_policy = "redirect-to-https"
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    cache_policy_id        = aws_cloudfront_cache_policy.static.id
    function_association {
      event_type   = "viewer-request"
      function_arn = aws_cloudfront_function.images.arn
    }
    compress = true
  }
  restrictions {
    geo_restriction { restriction_type = "none" }
  }
  viewer_certificate {
    acm_certificate_arn      = aws_acm_certificate_validation.edge.certificate_arn
    ssl_support_method       = "sni-only"
    minimum_protocol_version = "TLSv1.2_2021"
  }
}
resource "aws_route53_record" "www" {
  count   = var.publish_dns ? 1 : 0
  zone_id = var.public_zone_id
  name    = var.hosts["www"]
  type    = "A"
  alias {
    name                   = aws_cloudfront_distribution.main.domain_name
    zone_id                = aws_cloudfront_distribution.main.hosted_zone_id
    evaluate_target_health = false
  }
}
output "distribution_arn" { value = aws_cloudfront_distribution.main.arn }
output "distribution_id" { value = aws_cloudfront_distribution.main.id }
