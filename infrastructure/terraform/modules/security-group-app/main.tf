resource "aws_security_group" "screen_maintenance" {
  count       = var.local_screen_maintenance_enabled ? 1 : 0
  name        = var.local_screen_maintenance_name
  description = "Screen maintenance Lambda only"
  vpc_id      = var.network.vpc_id
}

resource "aws_vpc_security_group_egress_rule" "maintenance_cache" {
  count                        = var.local_screen_maintenance_enabled ? 1 : 0
  security_group_id            = aws_security_group.screen_maintenance[0].id
  referenced_security_group_id = var.network.sg_ids.cache
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}

resource "aws_vpc_security_group_ingress_rule" "maintenance_cache" {
  count                        = var.local_screen_maintenance_enabled ? 1 : 0
  security_group_id            = var.network.sg_ids.cache
  referenced_security_group_id = aws_security_group.screen_maintenance[0].id
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}

resource "aws_vpc_security_group_egress_rule" "maintenance_https" {
  count             = var.local_screen_maintenance_enabled ? 1 : 0
  security_group_id = aws_security_group.screen_maintenance[0].id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}
