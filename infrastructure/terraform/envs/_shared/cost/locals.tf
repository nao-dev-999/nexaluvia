locals {
  name = "ec-${var.environment}"
}
# AWS service monitor is account-wide; dev represents the shared non-prod account.
