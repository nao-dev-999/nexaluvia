output "aws_security_group_main" {
  value = { for k, v in aws_security_group.main : k => { id = v.id } }
}

output "aws_security_group_resolver" {
  value = { for k, v in aws_security_group.resolver : k => { id = v.id } }
}
