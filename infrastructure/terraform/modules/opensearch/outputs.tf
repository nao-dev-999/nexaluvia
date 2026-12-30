output "aws_opensearch_domain_main" {
  value = { domain_name = aws_opensearch_domain.main.domain_name, endpoint = aws_opensearch_domain.main.endpoint }
}
