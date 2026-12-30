terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"
    }
  }
}

variable "environment" { type = string }
variable "emails" { type = set(string) }
variable "monthly_budget_usd" { type = number }
variable "anomaly_enabled" { type = bool }
locals {
  name = "ec-${var.environment}"
}
# AWS service monitor is account-wide; dev represents the shared non-prod account.
resource "aws_ce_anomaly_monitor" "account" {
  count             = var.anomaly_enabled ? 1 : 0
  name              = "${local.name}-cost"
  monitor_type      = "DIMENSIONAL"
  monitor_dimension = "SERVICE"
}
resource "aws_ce_anomaly_subscription" "account" {
  count            = var.anomaly_enabled ? 1 : 0
  name             = "${local.name}-cost-daily"
  frequency        = "DAILY"
  monitor_arn_list = [aws_ce_anomaly_monitor.account[0].arn]
  dynamic "subscriber" {
    for_each = var.emails
    content {
      type    = "EMAIL"
      address = subscriber.value
    }
  }
  threshold_expression {
    dimension {
      key           = "ANOMALY_TOTAL_IMPACT_PERCENTAGE"
      match_options = ["GREATER_THAN_OR_EQUAL"]
      values        = ["50"]
    }
  }
  lifecycle {
    precondition {
      condition     = length(var.emails) > 0
      error_message = "Specify an approved cost notification email."
    }
  }
}
resource "aws_budgets_budget" "account" {
  count        = var.monthly_budget_usd == null ? 0 : 1
  name         = "${local.name}-monthly"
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
