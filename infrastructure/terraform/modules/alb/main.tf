resource "aws_lb_target_group" "alternate" {
  for_each             = var.environment == "dev" ? {} : { www = var.local_services.www, api = var.local_services.api, webhook = var.local_services.api }
  name                 = "${var.local_name}-${each.key}-green"
  port                 = each.value.port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = var.network.vpc_id
  deregistration_delay = 30
  health_check {
    path                = "/health"
    matcher             = "200"
    interval            = 10
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

resource "aws_lb" "main" {
  name                       = var.local_name
  internal                   = true
  load_balancer_type         = "application"
  security_groups            = [var.network.sg_ids.alb]
  subnets                    = var.network.subnets.entry
  drop_invalid_header_fields = true
  enable_deletion_protection = var.config.deletion_protection
  access_logs {
    bucket  = var.bucket_names["alb-logs"]
    enabled = true
  }
}

resource "aws_lb_target_group" "main" {
  for_each             = merge(var.local_services, { webhook = var.local_services.api })
  name                 = "${var.local_name}-${each.key}"
  port                 = each.value.port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = var.network.vpc_id
  deregistration_delay = 30
  health_check {
    interval            = 10
    healthy_threshold   = 2
    unhealthy_threshold = 3
    path                = each.value.health
    matcher             = "200"
  }
}

resource "aws_lb_listener" "main" {
  for_each          = toset(["443", "8443"])
  load_balancer_arn = aws_lb.main.arn
  port              = tonumber(each.key)
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = var.aws_acm_certificate_validation_alb.certificate_arn
  default_action {
    type = "fixed-response"
    fixed_response {
      content_type = "text/plain"
      message_body = "Not Found"
      status_code  = "404"
    }
  }
}

resource "aws_lb_listener_rule" "www" {
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 10
  action {
    type = "forward"
    forward {
      target_group {
        arn    = aws_lb_target_group.main["www"].arn
        weight = 100
      }
      dynamic "target_group" {
        for_each = var.environment == "dev" ? [] : [1]
        content {
          arn    = aws_lb_target_group.alternate["www"].arn
          weight = 0
        }
      }
    }
  }
  condition {
    host_header { values = [var.hosts["www"]] }
  }
  condition {
    source_ip { values = var.network.entry_cidrs }
  }
  lifecycle { ignore_changes = [action] }
}

resource "aws_lb_listener_rule" "admin" {
  count        = length(var.office_cidrs) > 0 ? 1 : 0
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 20
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.main["admin"].arn
  }
  condition {
    host_header { values = [var.hosts["admin"]] }
  }
  condition {
    source_ip { values = sort(tolist(var.office_cidrs)) }
  }
}

resource "aws_lb_listener_rule" "api" {
  listener_arn = aws_lb_listener.main["8443"].arn
  priority     = 10
  action {
    type = "forward"
    forward {
      target_group {
        arn    = aws_lb_target_group.main["api"].arn
        weight = 100
      }
      dynamic "target_group" {
        for_each = var.environment == "dev" ? [] : [1]
        content {
          arn    = aws_lb_target_group.alternate["api"].arn
          weight = 0
        }
      }
    }
  }
  condition {
    host_header { values = [var.hosts["api"]] }
  }
  lifecycle { ignore_changes = [action] }
}

resource "aws_lb_listener_rule" "webhook" {
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 5
  action {
    type = "forward"
    forward {
      target_group {
        arn    = aws_lb_target_group.main["webhook"].arn
        weight = 100
      }
      dynamic "target_group" {
        for_each = var.environment == "dev" ? [] : [1]
        content {
          arn    = aws_lb_target_group.alternate["webhook"].arn
          weight = 0
        }
      }
    }
  }
  condition {
    host_header { values = [var.hosts["www"]] }
  }
  condition {
    source_ip { values = var.network.entry_cidrs }
  }
  condition {
    path_pattern { values = ["/v1/webhooks/*"] }
  }
  condition {
    http_request_method { values = ["POST"] }
  }
  lifecycle { ignore_changes = [action] }
}

resource "aws_lb_listener_rule" "admin_canary" {
  count        = contains(keys(var.local_canaries), "admin-login") ? 1 : 0
  listener_arn = aws_lb_listener.main["443"].arn
  priority     = 21
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.main["admin"].arn
  }
  condition {
    host_header { values = [var.hosts["admin"]] }
  }
  condition {
    source_ip { values = var.network.app_cidrs }
  }
  condition {
    path_pattern { values = ["/login"] }
  }
}

resource "aws_lb_listener_rule" "maintenance" {
  for_each     = var.enable_operator_control ? { www = "443", api = "8443" } : {}
  listener_arn = aws_lb_listener.main[each.value].arn
  priority     = 6
  action {
    type = "fixed-response"
    fixed_response {
      content_type = each.key == "api" ? "application/json" : "text/html"
      message_body = each.key == "api" ? "{\"code\":\"E0008\" }" : "<!doctype html><html lang=\"ja\"><meta charset=\"utf-8\"><title>メンテナンス中</title><h1>メンテナンス中</h1><p>しばらくしてからアクセスしてください。</p></html>"
      status_code  = "503"
    }
  }
  condition {
    host_header { values = ["maintenance-disabled.invalid"] }
  }
  lifecycle { ignore_changes = [condition] }
}
