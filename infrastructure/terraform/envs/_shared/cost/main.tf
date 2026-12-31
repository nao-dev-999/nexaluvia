module "budgets" {
  source             = "../../../modules/budgets"
  local_name         = local.name
  monthly_budget_usd = var.monthly_budget_usd
  emails             = var.emails
}

module "cost_explorer" {
  source          = "../../../modules/cost-explorer"
  local_name      = local.name
  anomaly_enabled = var.anomaly_enabled
  emails          = var.emails
}
