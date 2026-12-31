output "aws_apigatewayv2_api_approval" {
  value = [for v in aws_apigatewayv2_api.approval : { api_endpoint = v.api_endpoint, execution_arn = v.execution_arn }]
}

output "aws_apigatewayv2_route_approval" {
  value      = { for k, v in aws_apigatewayv2_route.approval : k => {} }
  depends_on = [aws_apigatewayv2_route.approval]
}
