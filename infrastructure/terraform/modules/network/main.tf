variable "environment" { type = string }
variable "cidr" { type = string }
variable "nat_count" { type = number }
variable "office_cidrs" { type = set(string) }
variable "sftp_cidrs" { type = set(string) }
variable "cloudfront_sg_id" {
  type    = string
  default = null
}
locals {
  name = "ec-${var.environment}"
  azs  = ["apne1-az4", "apne1-az1"]
  subnets = {
    public-a = { az = 0, cidr = cidrsubnet(var.cidr, 8, 0), tier = "public" }
    public-c = { az = 1, cidr = cidrsubnet(var.cidr, 8, 1), tier = "public" }
    entry-a  = { az = 0, cidr = cidrsubnet(var.cidr, 8, 2), tier = "entry" }
    entry-c  = { az = 1, cidr = cidrsubnet(var.cidr, 8, 3), tier = "entry" }
    app-a    = { az = 0, cidr = cidrsubnet(var.cidr, 4, 1), tier = "app" }
    app-c    = { az = 1, cidr = cidrsubnet(var.cidr, 4, 2), tier = "app" }
    data-a   = { az = 0, cidr = cidrsubnet(var.cidr, 8, 64), tier = "data" }
    data-c   = { az = 1, cidr = cidrsubnet(var.cidr, 8, 65), tier = "data" }
  }
  connections = {
    alb-www        = ["alb", "www", 3000]
    alb-admin      = ["alb", "admin", 3000]
    alb-api        = ["alb", "api", 8080]
    www-alb        = ["www", "alb", 8443]
    admin-alb      = ["admin", "alb", 8443]
    www-cache      = ["www", "cache", 6379]
    admin-cache    = ["admin", "cache", 6379]
    api-cache      = ["api", "cache", 6379]
    api-db         = ["api", "db", 5432]
    api-search     = ["api", "search", 443]
    batch-db       = ["batch", "db", 5432]
    batch-search   = ["batch", "search", 443]
    migration-db   = ["migration", "db", 5432]
    work-db        = ["work", "db", 5432]
    rotation-db    = ["db-rotation", "db", 5432]
    synthetics-alb = ["synthetics", "alb", 443]
  }
  https_clients = toset(["www", "admin", "api", "batch", "migration", "work", "db-rotation", "synthetics"])
}
resource "aws_vpc" "main" {
  cidr_block           = var.cidr
  enable_dns_support   = true
  enable_dns_hostnames = true
  tags                 = { Name = local.name }
}
resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id
}
resource "aws_subnet" "main" {
  for_each                = local.subnets
  vpc_id                  = aws_vpc.main.id
  availability_zone_id    = local.azs[each.value.az]
  cidr_block              = each.value.cidr
  map_public_ip_on_launch = false
  tags                    = { Name = "${local.name}-${each.key}" }
}
resource "aws_eip" "nat" {
  count  = var.nat_count
  domain = "vpc"
  lifecycle { prevent_destroy = true }
}
resource "aws_nat_gateway" "main" {
  count         = var.nat_count
  allocation_id = aws_eip.nat[count.index].id
  subnet_id     = aws_subnet.main[count.index == 0 ? "public-a" : "public-c"].id
  depends_on    = [aws_internet_gateway.main]
}
resource "aws_route_table" "main" {
  for_each = local.subnets
  vpc_id   = aws_vpc.main.id
  tags     = { Name = "${local.name}-${each.key}" }
}
resource "aws_route_table_association" "main" {
  for_each       = local.subnets
  subnet_id      = aws_subnet.main[each.key].id
  route_table_id = aws_route_table.main[each.key].id
}
resource "aws_route" "public" {
  for_each               = { for k, v in local.subnets : k => v if v.tier == "public" }
  route_table_id         = aws_route_table.main[each.key].id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.main.id
}
resource "aws_route" "app" {
  for_each               = { for k, v in local.subnets : k => v if v.tier == "app" }
  route_table_id         = aws_route_table.main[each.key].id
  destination_cidr_block = "0.0.0.0/0"
  nat_gateway_id         = aws_nat_gateway.main[var.nat_count == 1 ? 0 : each.value.az].id
}
resource "aws_security_group" "main" {
  for_each    = toset(["alb", "www", "admin", "api", "batch", "migration", "work", "db-rotation", "synthetics", "db", "cache", "search"])
  name        = "${local.name}-${each.key}"
  description = "Restricted ${each.key} traffic"
  vpc_id      = aws_vpc.main.id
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
data "aws_ec2_managed_prefix_list" "cloudfront" {
  name = "com.amazonaws.global.cloudfront.origin-facing"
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
output "vpc_id" { value = aws_vpc.main.id }
output "subnets" {
  value = { for tier in ["entry", "app", "data"] : tier => [for k, s in aws_subnet.main : s.id if local.subnets[k].tier == tier] }
}
output "entry_cidrs" {
  value = [for k, s in local.subnets : s.cidr if s.tier == "entry"]
}
output "sg_ids" { value = { for k, s in aws_security_group.main : k => s.id } }

output "app_cidrs" { value = [for k, s in local.subnets : s.cidr if s.tier == "app"] }
