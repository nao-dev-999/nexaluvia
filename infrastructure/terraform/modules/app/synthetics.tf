variable "synthetics" {
  type = object({
    enabled           = optional(bool, false)
    singapore_enabled = optional(bool, false)
    top_text          = optional(string, "")
    product_path      = optional(string, "")
    product_text      = optional(string, "")
    admin_text        = optional(string, "")
    runtime           = optional(string, "syn-nodejs-5.4")
  })
  default = {}
  validation {
    condition = (!var.synthetics.singapore_enabled || var.synthetics.enabled) && (!var.synthetics.enabled || (
      length(var.synthetics.top_text) > 0 && length(var.synthetics.product_text) > 0 &&
      can(regex("^/[A-Za-z0-9/_-]+$", var.synthetics.product_path)) && length(var.synthetics.admin_text) > 0
    ))
    error_message = "Enabled canaries require approved public product path and fixed text for all three pages."
  }
}
locals {
  canaries = var.synthetics.enabled && contains(["test", "prod"], var.environment) ? {
    top         = { url = "https://${var.hosts["www"]}/", text = var.synthetics.top_text, private = false, minutes = 1 }
    product     = { url = "https://${var.hosts["www"]}${var.synthetics.product_path}", text = var.synthetics.product_text, private = false, minutes = 1 }
    admin-login = { url = "https://${var.hosts["admin"]}/login", text = var.synthetics.admin_text, private = true, minutes = 5 }
  } : {}
}
data "archive_file" "synthetics" {
  for_each    = local.canaries
  type        = "zip"
  output_path = "${path.root}/.terraform/canary-${each.key}.zip"
  source {
    filename = "nodejs/node_modules/check.js"
    content  = <<-JS
      const https = require('node:https');
      exports.handler = async () => {
        await new Promise((resolve, reject) => {
          const req = https.get(${jsonencode(each.value.url)}, {timeout: 15000}, res => {
            if (res.statusCode !== 200) { res.resume(); reject(new Error('Unexpected status')); return; }
            let body = '';
            res.setEncoding('utf8');
            res.on('data', chunk => {
              body += chunk;
              if (body.length > 2000000) req.destroy(new Error('Response too large'));
            });
            res.on('end', () => body.includes(${jsonencode(each.value.text)}) ? resolve() : reject(new Error('Expected text missing')));
            res.on('error', reject);
          });
          req.on('timeout', () => req.destroy(new Error('Timeout')));
          req.on('error', reject);
        });
      };
    JS
  }
}
resource "aws_iam_role" "synthetics" {
  for_each = local.canaries
  name     = "${local.name}-canary-${each.key}"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}
resource "aws_iam_role_policy" "synthetics" {
  for_each = local.canaries
  role     = aws_iam_role.synthetics[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat([
      { Effect = "Allow", Action = ["s3:PutObject", "s3:GetObject"], Resource = "arn:aws:s3:::${var.bucket_names["logs"]}/synthetics/${each.key}/*" },
      { Effect = "Allow", Action = ["s3:GetBucketLocation"], Resource = "arn:aws:s3:::${var.bucket_names["logs"]}" },
      { Effect = "Allow", Action = ["kms:GenerateDataKey", "kms:Decrypt"], Resource = var.data_key_arn, Condition = { StringEquals = { "kms:ViaService" = "s3.ap-northeast-1.amazonaws.com" } } },
      { Effect = "Allow", Action = ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents"], Resource = "arn:aws:logs:ap-northeast-1:${var.account_id}:log-group:/aws/lambda/cwsyn-${var.environment}-${each.key}-*" },
      { Effect = "Allow", Action = "cloudwatch:PutMetricData", Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = "CloudWatchSynthetics" } } }
    ], [for s in [{ Effect = "Allow", Action = ["ec2:CreateNetworkInterface", "ec2:DescribeNetworkInterfaces", "ec2:DeleteNetworkInterface", "ec2:DescribeSubnets", "ec2:DescribeSecurityGroups", "ec2:DescribeVpcs", "ec2:AssignPrivateIpAddresses", "ec2:UnassignPrivateIpAddresses"], Resource = "*" }] : s if each.value.private])
  })
}
resource "aws_synthetics_canary" "main" {
  for_each                 = local.canaries
  name                     = "${var.environment}-${each.key}"
  artifact_s3_location     = "s3://${var.bucket_names["logs"]}/synthetics/${each.key}/"
  execution_role_arn       = aws_iam_role.synthetics[each.key].arn
  handler                  = "check.handler"
  runtime_version          = var.synthetics.runtime
  zip_file                 = data.archive_file.synthetics[each.key].output_path
  start_canary             = true
  success_retention_period = 31
  failure_retention_period = 31
  schedule { expression = "rate(${each.value.minutes} ${each.value.minutes == 1 ? "minute" : "minutes"})" }
  run_config {
    timeout_in_seconds = 30
    memory_in_mb       = 960
  }
  dynamic "vpc_config" {
    for_each = each.value.private ? [1] : []
    content {
      subnet_ids         = var.network.subnets.app
      security_group_ids = [var.network.sg_ids.synthetics]
    }
  }
  depends_on = [aws_iam_role_policy.synthetics, aws_route53_record.private]
}
resource "aws_cloudwatch_metric_alarm" "synthetics" {
  for_each            = aws_synthetics_canary.main
  alarm_name          = "${local.name}-canary-${each.key}"
  namespace           = "CloudWatchSynthetics"
  metric_name         = "SuccessPercent"
  statistic           = "Average"
  period              = local.canaries[each.key].minutes * 60
  evaluation_periods  = 3
  datapoints_to_alarm = 3
  threshold           = 100
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  dimensions          = { CanaryName = each.value.name }
  alarm_actions       = [each.key == "admin-login" ? aws_sns_topic.alert.arn : local.high_topic_arn]
}
