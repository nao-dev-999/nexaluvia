resource "aws_vpc_endpoint" "s3" {
  vpc_id            = aws_vpc.main.id
  service_name      = "com.amazonaws.ap-northeast-1.s3"
  vpc_endpoint_type = "Gateway"
  route_table_ids   = [for k, v in aws_route_table.main : v.id if var.local_subnets[k].tier == "app"]
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect    = "Allow"
        Principal = "*"
        Action    = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:ListBucket", "s3:AbortMultipartUpload"]
        Condition = { StringEquals = { "aws:PrincipalAccount" = var.account_id } }
        Resource = flatten([for k in ["images", "static", "files", "archive", "oplogs", "logs"] : [
          "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-${k}",
          "arn:aws:s3:::${var.bucket_prefix}-${var.environment}-${k}/*"
        ]])
      },
      {
        # ECR uses presigned S3 layer URLs. This exception is read-only and
        # restricted to the AWS-managed regional bucket, not application data.
        Effect    = "Allow"
        Principal = "*"
        Action    = ["s3:GetObject"]
        Resource  = ["arn:aws:s3:::prod-ap-northeast-1-starport-layer-bucket/*"]
        Condition = { StringEquals = { "aws:SourceVpc" = aws_vpc.main.id }, Bool = { "aws:SecureTransport" = "true" } }
      }
    ]
  })
}

resource "aws_vpc_encryption_control" "main" {
  count  = var.encryption_monitor ? 1 : 0
  vpc_id = aws_vpc.main.id
  mode   = "monitor"
}

resource "aws_flow_log" "main" {
  vpc_id                   = aws_vpc.main.id
  traffic_type             = "ALL"
  log_destination          = var.aws_cloudwatch_log_group_flow.arn
  iam_role_arn             = var.aws_iam_role_flow.arn
  max_aggregation_interval = 60
}

resource "aws_vpc" "main" {
  cidr_block           = var.cidr
  enable_dns_support   = true
  enable_dns_hostnames = true
  tags                 = { Name = var.local_name }
}

resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id
}

resource "aws_subnet" "main" {
  for_each                = var.local_subnets
  vpc_id                  = aws_vpc.main.id
  availability_zone_id    = local.azs[each.value.az]
  cidr_block              = each.value.cidr
  map_public_ip_on_launch = false
  tags                    = { Name = "${var.local_name}-${each.key}" }
}

resource "aws_eip" "nat" {
  count  = var.nat_count
  domain = "vpc"
  lifecycle { prevent_destroy = true }
}

resource "aws_nat_gateway" "main" {
  count         = var.nat_count
  allocation_id = aws_eip.nat[count.index].id
  subnet_id     = aws_subnet.main[count.index == 0 ? "public-a" : "public-c"].id
  depends_on    = [aws_internet_gateway.main]
}

resource "aws_route_table" "main" {
  for_each = var.local_subnets
  vpc_id   = aws_vpc.main.id
  tags     = { Name = "${var.local_name}-${each.key}" }
}

resource "aws_route_table_association" "main" {
  for_each       = var.local_subnets
  subnet_id      = aws_subnet.main[each.key].id
  route_table_id = aws_route_table.main[each.key].id
}

resource "aws_route" "public" {
  for_each               = { for k, v in var.local_subnets : k => v if v.tier == "public" }
  route_table_id         = aws_route_table.main[each.key].id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.main.id
}

resource "aws_route" "app" {
  for_each               = { for k, v in var.local_subnets : k => v if v.tier == "app" }
  route_table_id         = aws_route_table.main[each.key].id
  destination_cidr_block = "0.0.0.0/0"
  nat_gateway_id         = aws_nat_gateway.main[var.nat_count == 1 ? 0 : each.value.az].id
}
