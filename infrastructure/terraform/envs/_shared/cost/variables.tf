variable "environment" { type = string }

variable "emails" { type = set(string) }

variable "monthly_budget_usd" { type = number }

variable "anomaly_enabled" { type = bool }
