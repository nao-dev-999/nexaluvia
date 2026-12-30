resource "aws_customer_gateway" "main" {
  count      = var.vpn.enabled ? 1 : 0
  bgp_asn    = var.vpn.customer_gateway_asn
  ip_address = var.vpn.customer_gateway_ip
  type       = "ipsec.1"
  tags       = { Name = var.local_name }
}

resource "aws_vpn_gateway" "main" {
  count  = var.vpn.enabled ? 1 : 0
  vpc_id = var.aws_vpc_main.id
  tags   = { Name = var.local_name }
}

resource "aws_vpn_connection" "main" {
  count                                = var.vpn.enabled ? 1 : 0
  vpn_gateway_id                       = aws_vpn_gateway.main[0].id
  customer_gateway_id                  = aws_customer_gateway.main[0].id
  type                                 = "ipsec.1"
  static_routes_only                   = var.vpn.static_routes_only
  preshared_key_storage                = "SecretsManager"
  tunnel1_ike_versions                 = ["ikev2"]
  tunnel2_ike_versions                 = ["ikev2"]
  tunnel1_phase1_encryption_algorithms = ["AES256"]
  tunnel2_phase1_encryption_algorithms = ["AES256"]
  tunnel1_phase2_encryption_algorithms = ["AES256"]
  tunnel2_phase2_encryption_algorithms = ["AES256"]
  tunnel1_phase1_integrity_algorithms  = ["SHA2-256"]
  tunnel2_phase1_integrity_algorithms  = ["SHA2-256"]
  tunnel1_phase2_integrity_algorithms  = ["SHA2-256"]
  tunnel2_phase2_integrity_algorithms  = ["SHA2-256"]
}

resource "aws_vpn_connection_route" "office" {
  for_each               = var.vpn.enabled && var.vpn.static_routes_only ? var.vpn.office_cidrs : toset([])
  vpn_connection_id      = aws_vpn_connection.main[0].id
  destination_cidr_block = each.value
}

resource "aws_vpn_gateway_route_propagation" "main" {
  for_each       = var.vpn.enabled ? { for k, v in var.aws_route_table_main : k => v if contains(["entry", "app"], var.local_subnets[k].tier) } : {}
  vpn_gateway_id = aws_vpn_gateway.main[0].id
  route_table_id = each.value.id
}
