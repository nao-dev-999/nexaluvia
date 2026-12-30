variable "dns_resolver" {
  type = object({
    inbound_enabled = optional(bool, false)
    forward_domains = optional(set(string), [])
    office_dns_ips  = optional(set(string), [])
  })
  default = {}
  validation {
    condition = alltrue([for ip in var.dns_resolver.office_dns_ips : can(cidrnetmask("${ip}/32"))]) && (
      length(var.dns_resolver.forward_domains) == 0 || length(var.dns_resolver.office_dns_ips) >= 2
    ) && alltrue([for d in var.dns_resolver.forward_domains : can(regex("^[a-zA-Z0-9-]+([.][a-zA-Z0-9-]+)+[.]?$", d))])
    error_message = "Provide at least two approved IPv4 DNS servers and explicit corporate domains for forwarding."
  }
}
locals {
  resolver_directions = toset(concat(var.dns_resolver.inbound_enabled ? ["INBOUND"] : [], length(var.dns_resolver.forward_domains) > 0 ? ["OUTBOUND"] : []))
  resolver_ports      = toset(["tcp", "udp"])
}
resource "aws_security_group" "resolver" {
  for_each    = local.resolver_directions
  name        = "${local.name}-dns-${lower(each.key)}"
  description = "Corporate DNS ${each.key} only"
  vpc_id      = aws_vpc.main.id
}
resource "aws_vpc_security_group_ingress_rule" "dns" {
  for_each          = { for p in setproduct(var.vpn.office_cidrs, local.resolver_ports) : "${p[0]}-${p[1]}" => p if var.dns_resolver.inbound_enabled }
  security_group_id = aws_security_group.resolver["INBOUND"].id
  cidr_ipv4         = each.value[0]
  ip_protocol       = each.value[1]
  from_port         = 53
  to_port           = 53
}
resource "aws_vpc_security_group_egress_rule" "dns" {
  for_each          = { for p in setproduct(var.dns_resolver.office_dns_ips, local.resolver_ports) : "${p[0]}-${p[1]}" => p if contains(local.resolver_directions, "OUTBOUND") }
  security_group_id = aws_security_group.resolver["OUTBOUND"].id
  cidr_ipv4         = "${each.value[0]}/32"
  ip_protocol       = each.value[1]
  from_port         = 53
  to_port           = 53
}
resource "aws_route53_resolver_endpoint" "dns" {
  for_each           = local.resolver_directions
  name               = "${local.name}-${lower(each.key)}"
  direction          = each.key
  security_group_ids = [aws_security_group.resolver[each.key].id]
  ip_address {
    subnet_id = aws_subnet.main["app-a"].id
  }
  ip_address {
    subnet_id = aws_subnet.main["app-c"].id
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
  name                 = "${local.name}-${substr(sha256(each.key), 0, 12)}"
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
  vpc_id           = aws_vpc.main.id
}
output "resolver_inbound_ips" {
  value = try([for ip in aws_route53_resolver_endpoint.dns["INBOUND"].ip_address : ip.ip], [])
}
output "vpn_tunnel_ips" {
  value = var.vpn.enabled ? [aws_vpn_connection.main[0].tunnel1_address, aws_vpn_connection.main[0].tunnel2_address] : []
}
