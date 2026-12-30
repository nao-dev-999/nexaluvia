resource "aws_iam_role" "backup" {
  count = var.environment == "prod" ? 1 : 0
  name  = "${var.local_name}-backup"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "backup.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy_attachment" "backup" {
  count      = var.environment == "prod" ? 1 : 0
  role       = aws_iam_role.backup[0].name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSBackupServiceRolePolicyForBackup"
}

resource "aws_iam_role" "replication" {
  count = var.environment == "prod" ? 1 : 0
  name  = "${var.local_name}-s3-replication"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "s3.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "replication" {
  count = var.environment == "prod" ? 1 : 0
  role  = aws_iam_role.replication[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["s3:GetReplicationConfiguration", "s3:ListBucket"], Resource = [for k in var.local_replicated_buckets : var.aws_s3_bucket_main[k].arn] },
      { Effect = "Allow", Action = ["s3:GetObjectVersionForReplication", "s3:GetObjectVersionAcl", "s3:GetObjectVersionTagging", "s3:GetObjectRetention", "s3:GetObjectLegalHold"], Resource = [for k in var.local_replicated_buckets : "${var.aws_s3_bucket_main[k].arn}/*"] },
      { Effect = "Allow", Action = ["s3:ReplicateObject", "s3:ReplicateTags", "s3:ReplicateDelete"], Resource = [for b in var.aws_s3_bucket_replica : "${b.arn}/*"] },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.key_arn },
      { Effect = "Allow", Action = ["kms:Encrypt"], Resource = var.replica_key_arn }
    ]
  })
}

resource "aws_iam_role" "malware" {
  for_each = var.local_malware_buckets
  name     = "${var.local_name}-malware-${each.key}"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "malware-protection-plan.guardduty.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "malware" {
  for_each = var.local_malware_buckets
  role     = aws_iam_role.malware[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["events:PutRule", "events:DeleteRule", "events:PutTargets", "events:RemoveTargets"], Resource = var.local_malware_rule_arn, Condition = { StringEquals = { "events:ManagedBy" = "malware-protection-plan.guardduty.amazonaws.com" } } },
      { Effect = "Allow", Action = ["events:DescribeRule", "events:ListTargetsByRule"], Resource = var.local_malware_rule_arn },
      { Effect = "Allow", Action = ["s3:GetBucketNotification", "s3:PutBucketNotification", "s3:ListBucket"], Resource = var.aws_s3_bucket_main[each.key].arn },
      { Effect = "Allow", Action = "s3:PutObject", Resource = "${var.aws_s3_bucket_main[each.key].arn}/malware-protection-resource-validation-object" },
      { Effect = "Allow", Action = ["s3:GetObject", "s3:GetObjectVersion", "s3:GetObjectTagging", "s3:GetObjectVersionTagging", "s3:PutObjectTagging", "s3:PutObjectVersionTagging"], Resource = [for prefix in each.value : "${var.aws_s3_bucket_main[each.key].arn}/${prefix}*"] },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = var.key_arn, Condition = { StringEquals = { "kms:ViaService" = "s3.ap-northeast-1.amazonaws.com" } } }
    ]
  })
}

resource "aws_iam_role" "rds_monitor" {
  name = "${var.local_name}-rds-monitor"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "monitoring.rds.amazonaws.com" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
    }]
  })
}

resource "aws_iam_role_policy_attachment" "rds_monitor" {
  role       = aws_iam_role.rds_monitor.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonRDSEnhancedMonitoringRole"
}

resource "aws_iam_role" "rotation" {
  for_each = var.db_rotation.targets
  name     = "${var.local_name}-db-rotation-${each.key}"
  assume_role_policy = jsonencode({
    Version = "2012-10-17", Statement = [{ Effect = "Allow", Principal = { Service = "lambda.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy" "rotation" {
  for_each = var.db_rotation.targets
  role     = aws_iam_role.rotation[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["secretsmanager:DescribeSecret", "secretsmanager:GetSecretValue", "secretsmanager:PutSecretValue", "secretsmanager:UpdateSecretVersionStage"], Resource = each.value.secret_arn },
      { Effect = "Allow", Action = "secretsmanager:GetRandomPassword", Resource = "*" },
      { Effect = "Allow", Action = ["kms:Decrypt", "kms:GenerateDataKey"], Resource = var.key_arn, Condition = { StringEquals = { "kms:ViaService" = "secretsmanager.ap-northeast-1.amazonaws.com" } } },
      # Lambda's Hyperplane ENI lifecycle requires these actions on all resources.
      # Restrict to service-side calls in Tokyo; deny use by the rotation function code.
      { Effect = "Allow", Action = local.rotation_eni_actions, Resource = "*", Condition = { StringEquals = { "aws:RequestedRegion" = "ap-northeast-1" }, Null = { "lambda:SourceFunctionArn" = "true" } } },
      { Effect = "Deny", Action = concat(local.rotation_eni_actions, ["ec2:DetachNetworkInterface"]), Resource = "*", Condition = { ArnEquals = { "lambda:SourceFunctionArn" = "arn:aws:lambda:ap-northeast-1:${var.account_id}:function:${var.local_name}-db-rotation-${each.key}" } } },
      { Effect = "Allow", Action = ["logs:CreateLogStream", "logs:PutLogEvents"], Resource = "${var.aws_cloudwatch_log_group_rotation[each.key].arn}:*" }
    ]
  })
}
