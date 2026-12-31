output "aws_lb_main" {
  value = { arn = aws_lb.main.arn, arn_suffix = aws_lb.main.arn_suffix, dns_name = aws_lb.main.dns_name, zone_id = aws_lb.main.zone_id }
}

output "aws_lb_listener_rule_api" {
  value = { arn = aws_lb_listener_rule.api.arn }
}

output "aws_lb_listener_rule_maintenance" {
  value = { for k, v in aws_lb_listener_rule.maintenance : k => { arn = v.arn } }
}

output "aws_lb_listener_rule_webhook" {
  value = { arn = aws_lb_listener_rule.webhook.arn }
}

output "aws_lb_listener_rule_www" {
  value = { arn = aws_lb_listener_rule.www.arn }
}

output "aws_lb_target_group_alternate" {
  value = { for k, v in aws_lb_target_group.alternate : k => { arn = v.arn, arn_suffix = v.arn_suffix } }
}

output "aws_lb_target_group_main" {
  value = { for k, v in aws_lb_target_group.main : k => { arn = v.arn, arn_suffix = v.arn_suffix } }
}

output "ready_aws_lb_listener_main" {
  value      = [for v in aws_lb_listener.main : v.id]
  depends_on = [aws_lb_listener.main]
}

output "ready_aws_lb_listener_rule_admin" {
  value      = [for v in aws_lb_listener_rule.admin : v.id]
  depends_on = [aws_lb_listener_rule.admin]
}

output "ready_aws_lb_listener_rule_api" {
  value      = aws_lb_listener_rule.api.id
  depends_on = [aws_lb_listener_rule.api]
}

output "ready_aws_lb_listener_rule_webhook" {
  value      = aws_lb_listener_rule.webhook.id
  depends_on = [aws_lb_listener_rule.webhook]
}

output "ready_aws_lb_listener_rule_www" {
  value      = aws_lb_listener_rule.www.id
  depends_on = [aws_lb_listener_rule.www]
}
