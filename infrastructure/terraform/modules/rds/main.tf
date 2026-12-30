resource "aws_db_subnet_group" "main" {
  name       = var.local_name
  subnet_ids = var.network.subnets.data
}

resource "aws_rds_cluster_parameter_group" "main" {
  name   = var.local_name
  family = "aurora-postgresql17"
  dynamic "parameter" {
    for_each = {
      "rds.force_ssl"                   = "1"
      timezone                          = "UTC"
      log_min_duration_statement        = "1000"
      log_parameter_max_length          = "0"
      log_parameter_max_length_on_error = "0"
      "pgaudit.log"                     = "none"
    }
    content {
      name         = parameter.key
      value        = parameter.value
      apply_method = "immediate"
    }
  }
  parameter {
    name         = "rds.logical_replication"
    value        = "0"
    apply_method = "pending-reboot"
  }
  parameter {
    name         = "shared_preload_libraries"
    value        = "pg_stat_statements,pgaudit"
    apply_method = "pending-reboot"
  }
}

resource "terraform_data" "ready_aws_rds_cluster_main" {
  input = [var.ready_aws_cloudwatch_log_group_postgresql]
}

resource "aws_rds_cluster" "main" {
  cluster_identifier              = var.local_name
  engine                          = "aurora-postgresql"
  engine_version                  = var.aurora_engine_version
  database_name                   = "ec"
  master_username                 = "ec_admin"
  manage_master_user_password     = true
  master_user_secret_kms_key_id   = var.key_arn
  storage_encrypted               = true
  kms_key_id                      = var.key_arn
  db_subnet_group_name            = aws_db_subnet_group.main.name
  db_cluster_parameter_group_name = aws_rds_cluster_parameter_group.main.name
  vpc_security_group_ids          = [var.network.sg_ids.db]
  backup_retention_period         = var.config.backup_days
  deletion_protection             = var.config.deletion_protection
  skip_final_snapshot             = false
  final_snapshot_identifier       = var.final_snapshot_identifier
  enabled_cloudwatch_logs_exports = ["postgresql"]
  depends_on                      = [terraform_data.ready_aws_rds_cluster_main]
  lifecycle { prevent_destroy = true }
}

resource "aws_rds_cluster_instance" "main" {
  count                           = var.config.db_count
  identifier                      = "${var.local_name}-${count.index + 1}"
  cluster_identifier              = aws_rds_cluster.main.id
  instance_class                  = var.config.db_class
  engine                          = aws_rds_cluster.main.engine
  engine_version                  = aws_rds_cluster.main.engine_version
  publicly_accessible             = false
  auto_minor_version_upgrade      = false
  monitoring_interval             = 60
  monitoring_role_arn             = var.aws_iam_role_rds_monitor.arn
  db_subnet_group_name            = aws_db_subnet_group.main.name
  performance_insights_enabled    = true
  performance_insights_kms_key_id = var.key_arn
}
