resource "aws_dynamodb_table" "approval" {
  count        = var.local_approval_enabled ? 1 : 0
  name         = var.local_approval_name
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "id"
  attribute {
    name = "id"
    type = "S"
  }
  ttl {
    attribute_name = "expires"
    enabled        = true
  }
  server_side_encryption { enabled = true }
}

resource "aws_dynamodb_table" "job_watch" {
  count        = var.local_job_watch_enabled ? 1 : 0
  name         = var.local_job_watch_name
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "id"
  attribute {
    name = "id"
    type = "S"
  }
  ttl {
    attribute_name = "expires"
    enabled        = true
  }
  server_side_encryption { enabled = true }
}
