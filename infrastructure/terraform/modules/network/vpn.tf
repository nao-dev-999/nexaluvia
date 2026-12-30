variable "vpn" {
  type = object({
    enabled              = optional(bool, false)
    customer_gateway_ip  = optional(string)
    customer_gateway_asn = optional(number)
    office_cidrs         = optional(set(string), [])
    static_routes_only   = optional(bool, false)
  })
  default = {}
  validation {
    condition = !var.vpn.enabled || (
      var.vpn.customer_gateway_ip != null &&
      var.vpn.customer_gateway_asn != null &&
      length(var.vpn.office_cidrs) > 0 &&
      alltrue([for c in var.vpn.office_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    )
    error_message = "Enabled VPN requires an approved customer gateway IP, ASN and non-default office CIDRs."
  }
}
resource "aws_customer_gateway" "main" {
  count      = var.vpn.enabled ? 1 : 0
  bgp_asn    = var.vpn.customer_gateway_asn
  ip_address = var.vpn.customer_gateway_ip
  type       = "ipsec.1"
  tags       = { Name = local.name }
}
resource "aws_vpn_gateway" "main" {
  count  = var.vpn.enabled ? 1 : 0
  vpc_id = aws_vpc.main.id
  tags   = { Name = local.name }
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
  for_each       = var.vpn.enabled ? { for k, v in aws_route_table.main : k => v if contains(["entry", "app"], local.subnets[k].tier) } : {}
  vpn_gateway_id = aws_vpn_gateway.main[0].id
  route_table_id = each.value.id
}
output "vpn_id" { value = try(aws_vpn_connection.main[0].id, null) }
