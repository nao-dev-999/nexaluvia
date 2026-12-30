resource "terraform_data" "ready_aws_cloudfront_vpc_origin_alb" {
  input = [var.ready_aws_lb_listener_main]
}

resource "aws_cloudfront_vpc_origin" "alb" {
  vpc_origin_endpoint_config {
    name                   = var.local_name
    arn                    = var.aws_lb_main.arn
    http_port              = 80
    https_port             = 443
    origin_protocol_policy = "https-only"
    origin_ssl_protocols {
      items    = ["TLSv1.2"]
      quantity = 1
    }
  }
  depends_on = [terraform_data.ready_aws_cloudfront_vpc_origin_alb]
}

resource "aws_cloudfront_origin_access_control" "s3" {
  name                              = var.local_name
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

resource "aws_cloudfront_origin_request_policy" "dynamic" {
  name = "${var.local_name}-dynamic"
  cookies_config { cookie_behavior = "all" }
  query_strings_config { query_string_behavior = "all" }
  headers_config {
    header_behavior = "allViewerAndWhitelistCloudFront"
    headers { items = ["CloudFront-Viewer-Address"] }
  }
}

resource "aws_cloudfront_function" "images" {
  name    = "${var.local_name}-images"
  runtime = "cloudfront-js-2.0"
  publish = true
  code    = "function handler(event) { var req = event.request; req.uri = req.uri.substring(7); return req; }"
}

resource "aws_cloudfront_cache_policy" "static" {
  name        = "${var.local_name}-static"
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
  web_acl_id      = var.aws_wafv2_web_acl_main.arn
  origin {
    domain_name = var.aws_lb_main.dns_name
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
    acm_certificate_arn      = var.aws_acm_certificate_validation_edge.certificate_arn
    ssl_support_method       = "sni-only"
    minimum_protocol_version = "TLSv1.2_2021"
  }
}
