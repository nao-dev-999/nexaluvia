resource "aws_ecr_repository" "main" {
  for_each             = contains(["dev", "prod"], var.environment) ? var.local_services : toset([])
  name                 = "ec-${each.key}"
  image_tag_mutability = "IMMUTABLE"
  image_scanning_configuration { scan_on_push = true }
  encryption_configuration { encryption_type = "AES256" }
  lifecycle { prevent_destroy = true }
}
