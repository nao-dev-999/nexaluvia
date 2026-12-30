resource "aws_security_group" "main" {
  for_each    = toset(["alb", "www", "admin", "api", "batch", "migration", "work", "db-rotation", "synthetics", "db", "cache", "search"])
  name        = "${var.local_name}-${each.key}"
  description = "Restricted ${each.key} traffic"
  vpc_id      = var.aws_vpc_main.id
}

resource "aws_vpc_security_group_ingress_rule" "pair" {
  for_each                     = local.connections
  security_group_id            = aws_security_group.main[each.value[1]].id
  referenced_security_group_id = aws_security_group.main[each.value[0]].id
  ip_protocol                  = "tcp"
  from_port                    = tonumber(each.value[2])
  to_port                      = tonumber(each.value[2])
}

resource "aws_vpc_security_group_egress_rule" "pair" {
  for_each                     = local.connections
  security_group_id            = aws_security_group.main[each.value[0]].id
  referenced_security_group_id = aws_security_group.main[each.value[1]].id
  ip_protocol                  = "tcp"
  from_port                    = tonumber(each.value[2])
  to_port                      = tonumber(each.value[2])
}

resource "aws_vpc_security_group_egress_rule" "https" {
  for_each          = local.https_clients
  security_group_id = aws_security_group.main[each.key].id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_egress_rule" "sftp" {
  for_each          = var.sftp_cidrs
  security_group_id = aws_security_group.main["batch"].id
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 22
  to_port           = 22
}

resource "aws_vpc_security_group_ingress_rule" "office" {
  for_each          = var.office_cidrs
  security_group_id = aws_security_group.main["alb"].id
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_ingress_rule" "cloudfront_bootstrap" {
  count             = var.cloudfront_sg_id == null ? 1 : 0
  security_group_id = aws_security_group.main["alb"].id
  prefix_list_id    = data.aws_ec2_managed_prefix_list.cloudfront.id
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_ingress_rule" "cloudfront_service" {
  count                        = var.cloudfront_sg_id == null ? 0 : 1
  security_group_id            = aws_security_group.main["alb"].id
  referenced_security_group_id = var.cloudfront_sg_id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443
}

resource "aws_security_group" "resolver" {
  for_each    = var.local_resolver_directions
  name        = "${var.local_name}-dns-${lower(each.key)}"
  description = "Corporate DNS ${each.key} only"
  vpc_id      = var.aws_vpc_main.id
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
  for_each          = { for p in setproduct(var.dns_resolver.office_dns_ips, local.resolver_ports) : "${p[0]}-${p[1]}" => p if contains(var.local_resolver_directions, "OUTBOUND") }
  security_group_id = aws_security_group.resolver["OUTBOUND"].id
  cidr_ipv4         = "${each.value[0]}/32"
  ip_protocol       = each.value[1]
  from_port         = 53
  to_port           = 53
}
