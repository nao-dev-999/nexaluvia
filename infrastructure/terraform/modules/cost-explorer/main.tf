resource "aws_ce_anomaly_monitor" "account" {
  count             = var.anomaly_enabled ? 1 : 0
  name              = "${var.local_name}-cost"
  monitor_type      = "DIMENSIONAL"
  monitor_dimension = "SERVICE"
}

resource "aws_ce_anomaly_subscription" "account" {
  count            = var.anomaly_enabled ? 1 : 0
  name             = "${var.local_name}-cost-daily"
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
