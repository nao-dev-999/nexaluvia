moved {
  from = aws_vpc_endpoint.s3
  to   = module.vpc.aws_vpc_endpoint.s3
}

moved {
  from = aws_vpc_encryption_control.main
  to   = module.vpc.aws_vpc_encryption_control.main
}

moved {
  from = aws_cloudwatch_log_group.flow
  to   = module.cloudwatch.aws_cloudwatch_log_group.flow
}

moved {
  from = aws_iam_role.flow
  to   = module.iam.aws_iam_role.flow
}

moved {
  from = aws_iam_role_policy.flow
  to   = module.iam.aws_iam_role_policy.flow
}

moved {
  from = aws_flow_log.main
  to   = module.vpc.aws_flow_log.main
}

moved {
  from = aws_vpc.main
  to   = module.vpc.aws_vpc.main
}

moved {
  from = aws_internet_gateway.main
  to   = module.vpc.aws_internet_gateway.main
}

moved {
  from = aws_subnet.main
  to   = module.vpc.aws_subnet.main
}

moved {
  from = aws_eip.nat
  to   = module.vpc.aws_eip.nat
}

moved {
  from = aws_nat_gateway.main
  to   = module.vpc.aws_nat_gateway.main
}

moved {
  from = aws_route_table.main
  to   = module.vpc.aws_route_table.main
}

moved {
  from = aws_route_table_association.main
  to   = module.vpc.aws_route_table_association.main
}

moved {
  from = aws_route.public
  to   = module.vpc.aws_route.public
}

moved {
  from = aws_route.app
  to   = module.vpc.aws_route.app
}

moved {
  from = aws_security_group.main
  to   = module.security_group.aws_security_group.main
}

moved {
  from = aws_vpc_security_group_ingress_rule.pair
  to   = module.security_group.aws_vpc_security_group_ingress_rule.pair
}

moved {
  from = aws_vpc_security_group_egress_rule.pair
  to   = module.security_group.aws_vpc_security_group_egress_rule.pair
}

moved {
  from = aws_vpc_security_group_egress_rule.https
  to   = module.security_group.aws_vpc_security_group_egress_rule.https
}

moved {
  from = aws_vpc_security_group_egress_rule.sftp
  to   = module.security_group.aws_vpc_security_group_egress_rule.sftp
}

moved {
  from = aws_vpc_security_group_ingress_rule.office
  to   = module.security_group.aws_vpc_security_group_ingress_rule.office
}

moved {
  from = aws_vpc_security_group_ingress_rule.cloudfront_bootstrap
  to   = module.security_group.aws_vpc_security_group_ingress_rule.cloudfront_bootstrap
}

moved {
  from = aws_vpc_security_group_ingress_rule.cloudfront_service
  to   = module.security_group.aws_vpc_security_group_ingress_rule.cloudfront_service
}

moved {
  from = aws_security_group.resolver
  to   = module.security_group.aws_security_group.resolver
}

moved {
  from = aws_vpc_security_group_ingress_rule.dns
  to   = module.security_group.aws_vpc_security_group_ingress_rule.dns
}

moved {
  from = aws_vpc_security_group_egress_rule.dns
  to   = module.security_group.aws_vpc_security_group_egress_rule.dns
}

moved {
  from = aws_route53_resolver_endpoint.dns
  to   = module.route53.aws_route53_resolver_endpoint.dns
}

moved {
  from = aws_route53_resolver_rule.forward
  to   = module.route53.aws_route53_resolver_rule.forward
}

moved {
  from = aws_route53_resolver_rule_association.forward
  to   = module.route53.aws_route53_resolver_rule_association.forward
}

moved {
  from = aws_customer_gateway.main
  to   = module.vpn.aws_customer_gateway.main
}

moved {
  from = aws_vpn_gateway.main
  to   = module.vpn.aws_vpn_gateway.main
}

moved {
  from = aws_vpn_connection.main
  to   = module.vpn.aws_vpn_connection.main
}

moved {
  from = aws_vpn_connection_route.office
  to   = module.vpn.aws_vpn_connection_route.office
}

moved {
  from = aws_vpn_gateway_route_propagation.main
  to   = module.vpn.aws_vpn_gateway_route_propagation.main
}
