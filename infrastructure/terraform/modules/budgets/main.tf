resource "aws_budgets_budget" "account" {
  count        = var.monthly_budget_usd == null ? 0 : 1
  name         = "${var.local_name}-monthly"
  budget_type  = "COST"
  limit_amount = tostring(var.monthly_budget_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"
  dynamic "notification" {
    for_each = toset([80, 100])
    content {
      comparison_operator        = "GREATER_THAN"
      threshold                  = notification.value
      threshold_type             = "PERCENTAGE"
      notification_type          = "ACTUAL"
      subscriber_email_addresses = var.emails
    }
  }
  lifecycle {
    precondition {
      condition     = var.monthly_budget_usd > 0 && length(var.emails) > 0
      error_message = "Specify an approved positive monthly budget and notification emails."
    }
  }
}
