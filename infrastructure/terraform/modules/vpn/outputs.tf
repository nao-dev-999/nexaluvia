output "aws_vpn_connection_main" {
  value = [for v in aws_vpn_connection.main : { id = v.id, tunnel1_address = v.tunnel1_address, tunnel2_address = v.tunnel2_address }]
}
