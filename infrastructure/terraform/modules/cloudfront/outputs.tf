output "aws_cloudfront_distribution_main" {
  value = { arn = aws_cloudfront_distribution.main.arn, domain_name = aws_cloudfront_distribution.main.domain_name, hosted_zone_id = aws_cloudfront_distribution.main.hosted_zone_id, id = aws_cloudfront_distribution.main.id }
}
