moved {
  from = aws_ce_anomaly_monitor.account
  to   = module.cost_explorer.aws_ce_anomaly_monitor.account
}

moved {
  from = aws_ce_anomaly_subscription.account
  to   = module.cost_explorer.aws_ce_anomaly_subscription.account
}

moved {
  from = aws_budgets_budget.account
  to   = module.budgets.aws_budgets_budget.account
}
