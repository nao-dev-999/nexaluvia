output "vpc_id" { value = module.vpc.aws_vpc_main.id }

output "subnets" {
  value = { for tier in ["entry", "app", "data"] : tier => [for k, s in module.vpc.aws_subnet_main : s.id if local.subnets[k].tier == tier] }
}

output "entry_cidrs" {
  value = [for k, s in local.subnets : s.cidr if s.tier == "entry"]
}

output "sg_ids" { value = { for k, s in module.security_group.aws_security_group_main : k => s.id } }

output "app_cidrs" { value = [for k, s in local.subnets : s.cidr if s.tier == "app"] }

output "resolver_inbound_ips" {
  value = try([for ip in module.route53.aws_route53_resolver_endpoint_dns["INBOUND"].ip_address : ip.ip], [])
}

output "vpn_tunnel_ips" {
  value = var.vpn.enabled ? [module.vpn.aws_vpn_connection_main[0].tunnel1_address, module.vpn.aws_vpn_connection_main[0].tunnel2_address] : []
}

output "vpn_id" { value = try(module.vpn.aws_vpn_connection_main[0].id, null) }
