data "archive_file" "rotation" {
  count       = length(var.db_rotation.targets) > 0 ? 1 : 0
  type        = "zip"
  source_file = "${path.module}/lambda/db_rotation.py"
  output_path = "${path.root}/.terraform/db_rotation.zip"
}
