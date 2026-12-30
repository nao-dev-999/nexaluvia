output "aws_acm_certificate_alb" {
  value = { arn = aws_acm_certificate.alb.arn, domain_validation_options = aws_acm_certificate.alb.domain_validation_options }
}

output "aws_acm_certificate_edge" {
  value = { arn = aws_acm_certificate.edge.arn }
}

output "aws_acm_certificate_validation_alb" {
  value = { certificate_arn = aws_acm_certificate_validation.alb.certificate_arn }
}

output "aws_acm_certificate_validation_edge" {
  value = { certificate_arn = aws_acm_certificate_validation.edge.certificate_arn }
}
