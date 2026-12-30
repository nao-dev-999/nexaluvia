resource "aws_lb_target_group" "alternate" {
  for_each             = var.environment == "dev" ? {} : { www = local.services.www, api = local.services.api, webhook = local.services.api }
  name                 = "${local.name}-${each.key}-green"
  port                 = each.value.port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = var.network.vpc_id
  deregistration_delay = 30
  health_check {
    path                = "/health"
    matcher             = "200"
    interval            = 10
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}
resource "aws_iam_role" "deploy" {
  count = var.environment == "dev" ? 0 : 1
  name  = "${local.name}-ecs-deploy"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ecs.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
    }]
  })
}
resource "aws_iam_role_policy_attachment" "deploy" {
  count      = var.environment == "dev" ? 0 : 1
  role       = aws_iam_role.deploy[0].name
  policy_arn = "arn:aws:iam::aws:policy/AmazonECSInfrastructureRolePolicyForLoadBalancers"
}
