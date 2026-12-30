variable "enable_edge_s3_logs" {
  type    = bool
  default = false
}
resource "aws_cloudwatch_log_delivery_source" "cloudfront" {
  provider     = aws.global
  count        = var.enable_edge_s3_logs ? 1 : 0
  name         = "${local.name}-cloudfront"
  log_type     = "ACCESS_LOGS"
  resource_arn = aws_cloudfront_distribution.main.arn
}
resource "aws_cloudwatch_log_delivery_destination" "cloudfront" {
  provider      = aws.global
  count         = var.enable_edge_s3_logs ? 1 : 0
  name          = "${local.name}-cloudfront-s3"
  output_format = "json"
  delivery_destination_configuration {
    destination_resource_arn = "arn:aws:s3:::${var.bucket_names["logs"]}/cloudfront"
  }
}
resource "aws_cloudwatch_log_delivery" "cloudfront" {
  provider                 = aws.global
  count                    = var.enable_edge_s3_logs ? 1 : 0
  delivery_source_name     = aws_cloudwatch_log_delivery_source.cloudfront[0].name
  delivery_destination_arn = aws_cloudwatch_log_delivery_destination.cloudfront[0].arn
  # Do not include cookies, query strings or referrers in access logs.
  record_fields = ["date", "time", "x-edge-location", "c-ip", "cs-method", "cs(Host)", "cs-uri-stem", "sc-status", "time-taken", "x-edge-result-type", "x-edge-request-id"]
}
