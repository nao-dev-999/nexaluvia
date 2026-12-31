output "aws_security_group_screen_maintenance" {
  value = [for v in aws_security_group.screen_maintenance : { id = v.id }]
}
