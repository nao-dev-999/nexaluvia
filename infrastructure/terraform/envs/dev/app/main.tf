variable "certificate_arn" { type = string }
variable "hosts" { type = map(string) }
variable "office_cidrs" {
  type = set(string)
  validation {
    condition     = length(var.office_cidrs) > 0 && length(var.office_cidrs) <= 3 && alltrue([for c in var.office_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify one to three approved IPv4 CIDRs."
  }
}
variable "images" { type = map(string) }
variable "secret_arns" {
  type    = map(map(string))
  default = {}
}
module "app" {
  source              = "../../../modules/app"
  environment         = local.environment
  config              = module.profile.config
  network             = data.terraform_remote_state.base.outputs.network
  endpoints           = data.terraform_remote_state.data.outputs.endpoints
  certificate_arn     = var.certificate_arn
  hosts               = var.hosts
  office_cidrs        = var.office_cidrs
  images              = var.images
  execution_role_arns = data.terraform_remote_state.base.outputs.execution_role_arns
  task_role_arns = data.terraform_remote_state.base.outputs.task_role_arns
  secret_arns         = var.secret_arns
}
output "alb_arn" { value = module.app.alb_arn }
output "alb_dns_name" { value = module.app.alb_dns_name }
output "cluster_name" { value = module.app.cluster_name }
