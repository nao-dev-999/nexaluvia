output "aws_route_table_main" {
  value = { for k, v in aws_route_table.main : k => { id = v.id } }
}

output "aws_subnet_main" {
  value = { for k, v in aws_subnet.main : k => { id = v.id } }
}

output "aws_vpc_main" {
  value = { id = aws_vpc.main.id }
}
