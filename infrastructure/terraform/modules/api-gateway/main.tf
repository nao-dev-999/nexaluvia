resource "aws_apigatewayv2_api" "approval" {
  count         = var.local_approval_enabled ? 1 : 0
  name          = var.local_approval_name
  protocol_type = "HTTP"
}

resource "aws_apigatewayv2_integration" "approval" {
  count                  = var.local_approval_enabled ? 1 : 0
  api_id                 = aws_apigatewayv2_api.approval[0].id
  integration_type       = "AWS_PROXY"
  integration_uri        = var.aws_lambda_function_approval[0].invoke_arn
  payload_format_version = "2.0"
}

resource "aws_apigatewayv2_route" "approval" {
  for_each           = var.local_approval_enabled ? toset(["confirm", "approve"]) : toset([])
  api_id             = aws_apigatewayv2_api.approval[0].id
  route_key          = "POST /approvals/{id}/${each.key}"
  authorization_type = "AWS_IAM"
  target             = "integrations/${aws_apigatewayv2_integration.approval[0].id}"
}

resource "aws_apigatewayv2_stage" "approval" {
  count       = var.local_approval_enabled ? 1 : 0
  api_id      = aws_apigatewayv2_api.approval[0].id
  name        = "$default"
  auto_deploy = true
  access_log_settings {
    destination_arn = var.approval_access_log_arn
    format = jsonencode({
      requestId      = "$context.requestId"
      requestTime    = "$context.requestTime"
      method         = "$context.httpMethod"
      route          = "$context.routeKey"
      status         = "$context.status"
      responseLength = "$context.responseLength"
      caller         = "$context.identity.caller"
      sourceIp       = "$context.identity.sourceIp"
    })
  }
  default_route_settings {
    throttling_burst_limit = 5
    throttling_rate_limit  = 2
  }
}
