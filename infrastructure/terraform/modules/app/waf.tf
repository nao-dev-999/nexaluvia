resource "aws_wafv2_ip_set" "viewer" {
  provider           = aws.global
  count              = var.environment == "prod" ? 0 : 1
  name               = "${local.name}-viewer"
  scope              = "CLOUDFRONT"
  ip_address_version = "IPV4"
  addresses          = sort(tolist(var.viewer_cidrs))
}
resource "aws_wafv2_ip_set" "webhook" {
  provider           = aws.global
  count              = length(var.webhook_cidrs) == 0 ? 0 : 1
  name               = "${local.name}-webhook"
  scope              = "CLOUDFRONT"
  ip_address_version = "IPV4"
  addresses          = sort(tolist(var.webhook_cidrs))
}
resource "aws_wafv2_web_acl" "main" {
  provider = aws.global
  name     = local.name
  scope    = "CLOUDFRONT"
  default_action {
    allow {}
  }
  visibility_config {
    cloudwatch_metrics_enabled = true
    metric_name                = local.name
    sampled_requests_enabled   = false
  }
  dynamic "rule" {
    for_each = var.environment == "prod" ? [] : [1]
    content {
      name     = "nonprod-allowlist"
      priority = 0
      action {
        block {}
      }
      statement {
        not_statement {
          statement {
            ip_set_reference_statement { arn = aws_wafv2_ip_set.viewer[0].arn }
          }
        }
      }
      visibility_config {
        cloudwatch_metrics_enabled = true
        metric_name                = "${local.name}-allowlist"
        sampled_requests_enabled   = false
      }
    }
  }
  rule {
    name     = "block-direct-api"
    priority = 1
    action {
      block {}
    }
    statement {
      and_statement {
        statement {
          byte_match_statement {
            search_string         = "/v1/"
            positional_constraint = "STARTS_WITH"
            field_to_match {
              uri_path {}
            }
            text_transformation {
              priority = 0
              type     = "URL_DECODE"
            }
          }
        }
        statement {
          not_statement {
            statement {
              byte_match_statement {
                search_string         = "/v1/webhooks/"
                positional_constraint = "STARTS_WITH"
                field_to_match {
                  uri_path {}
                }
                text_transformation {
                  priority = 0
                  type     = "URL_DECODE"
                }
              }
            }
          }
        }
      }
    }
    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${local.name}-direct-api"
      sampled_requests_enabled   = false
    }
  }
  rule {
    name     = "webhook-post-only"
    priority = 2
    action {
      block {}
    }
    statement {
      and_statement {
        statement {
          byte_match_statement {
            search_string         = "/v1/webhooks/"
            positional_constraint = "STARTS_WITH"
            field_to_match {
              uri_path {}
            }
            text_transformation {
              priority = 0
              type     = "URL_DECODE"
            }
          }
        }
        statement {
          not_statement {
            statement {
              byte_match_statement {
                search_string         = "POST"
                positional_constraint = "EXACTLY"
                field_to_match {
                  method {}
                }
                text_transformation {
                  priority = 0
                  type     = "NONE"
                }
              }
            }
          }
        }
      }
    }
    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${local.name}-webhook-method"
      sampled_requests_enabled   = false
    }
  }
  dynamic "rule" {
    for_each = length(var.webhook_cidrs) > 0 ? [1] : []
    content {
      name     = "webhook-source"
      priority = 3
      action {
        block {}
      }
      statement {
        and_statement {
          statement {
            byte_match_statement {
              search_string         = "/v1/webhooks/"
              positional_constraint = "STARTS_WITH"
              field_to_match {
                uri_path {}
              }
              text_transformation {
                priority = 0
                type     = "URL_DECODE"
              }
            }
          }
          statement {
            not_statement {
              statement {
                ip_set_reference_statement { arn = aws_wafv2_ip_set.webhook[0].arn }
              }
            }
          }
        }
      }
      visibility_config {
        cloudwatch_metrics_enabled = true
        metric_name                = "${local.name}-webhook-source"
        sampled_requests_enabled   = false
      }
    }
  }
  rule {
    name     = "rate"
    priority = 5
    action {
      dynamic "block" {
        for_each = var.waf_block ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = var.waf_block ? [] : [1]
        content {}
      }
    }
    statement {
      rate_based_statement {
        limit                 = 2000
        aggregate_key_type    = "IP"
        evaluation_window_sec = 300
        scope_down_statement {
          not_statement {
            statement {
              byte_match_statement {
                search_string         = "/v1/webhooks/"
                positional_constraint = "STARTS_WITH"
                field_to_match {
                  uri_path {}
                }
                text_transformation {
                  priority = 0
                  type     = "URL_DECODE"
                }
              }
            }
          }
        }
      }
    }
    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${local.name}-rate"
      sampled_requests_enabled   = false
    }
  }
  dynamic "rule" {
    for_each = { AWSManagedRulesAmazonIpReputationList = 10, AWSManagedRulesCommonRuleSet = 20, AWSManagedRulesKnownBadInputsRuleSet = 30, AWSManagedRulesSQLiRuleSet = 40 }
    content {
      name     = rule.key
      priority = rule.value
      override_action {
        dynamic "none" {
          for_each = var.waf_block ? [1] : []
          content {}
        }
        dynamic "count" {
          for_each = var.waf_block ? [] : [1]
          content {}
        }
      }
      statement {
        managed_rule_group_statement {
          name        = rule.key
          vendor_name = "AWS"
          dynamic "rule_action_override" {
            for_each = rule.key == "AWSManagedRulesCommonRuleSet" ? ["SizeRestrictions_BODY"] : []
            content {
              name = rule_action_override.value
              action_to_use {
                count {}
              }
            }
          }
        }
      }
      visibility_config {
        cloudwatch_metrics_enabled = true
        metric_name                = rule.key
        sampled_requests_enabled   = false
      }
    }
  }
}

resource "aws_cloudwatch_log_group" "waf" {
  provider          = aws.global
  name              = "aws-waf-logs-${local.name}"
  retention_in_days = 365
}
resource "aws_wafv2_web_acl_logging_configuration" "main" {
  provider                = aws.global
  resource_arn            = aws_wafv2_web_acl.main.arn
  log_destination_configs = [var.enable_edge_s3_logs ? "arn:aws:s3:::${var.bucket_names["waf-logs"]}" : aws_cloudwatch_log_group.waf.arn]
  redacted_fields {
    single_header { name = "authorization" }
  }
  redacted_fields {
    single_header { name = "cookie" }
  }
  redacted_fields {
    query_string {}
  }
}
