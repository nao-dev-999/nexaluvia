resource "aws_route53_resolver_endpoint" "dns" {
  for_each           = var.local_resolver_directions
  name               = "${var.local_name}-${lower(each.key)}"
  direction          = each.key
  security_group_ids = [var.aws_security_group_resolver[each.key].id]
  ip_address {
    subnet_id = var.aws_subnet_main["app-a"].id
  }
  ip_address {
    subnet_id = var.aws_subnet_main["app-c"].id
  }
  lifecycle {
    precondition {
      condition     = var.vpn.enabled && length(var.vpn.office_cidrs) > 0
      error_message = "Corporate DNS resolver requires an approved VPN and office network."
    }
  }
}

resource "aws_route53_resolver_rule" "forward" {
  for_each             = var.dns_resolver.forward_domains
  name                 = "${var.local_name}-${substr(sha256(each.key), 0, 12)}"
  domain_name          = each.key
  rule_type            = "FORWARD"
  resolver_endpoint_id = aws_route53_resolver_endpoint.dns["OUTBOUND"].id
  dynamic "target_ip" {
    for_each = var.dns_resolver.office_dns_ips
    content {
      ip   = target_ip.value
      port = 53
    }
  }
}

resource "aws_route53_resolver_rule_association" "forward" {
  for_each         = aws_route53_resolver_rule.forward
  resolver_rule_id = each.value.id
  vpc_id           = var.aws_vpc_main.id
}
