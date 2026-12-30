variable "bucket_prefix" { type = string }
resource "aws_vpc_endpoint" "s3" {
  vpc_id            = aws_vpc.main.id
  service_name      = "com.amazonaws.ap-northeast-1.s3"
  vpc_endpoint_type = "Gateway"
  route_table_ids   = [for k, v in aws_route_table.main : v.id if local.subnets[k].tier == "app"]
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect    = "Allow"
        Principal = "*"
        Action    = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:ListBucket", "s3:AbortMultipartUpload"]
        Resource = flatten([for k in ["images", "static", "files", "archive", "oplogs", "logs"] : [
          "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-${k}",
          "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-${k}/*"
        ]])
      },
      {
        Effect    = "Allow"
        Principal = "*"
        Action    = ["s3:GetObject"]
        Resource  = ["arn:aws:s3:::prod-ap-northeast-1-starport-layer-bucket/*"]
      }
    ]
  })
}
