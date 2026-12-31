variable "aws_acm_certificate_alb" { type = any }

variable "aws_cloudfront_distribution_main" { type = any }

variable "aws_lb_main" { type = any }

variable "hosts" {
  type = map(string)
  validation {
    condition     = toset(keys(var.hosts)) == toset(["www", "admin", "api"]) && length(distinct(values(var.hosts))) == 3 && alltrue([for h in values(var.hosts) : can(regex("^[A-Za-z0-9.-]+[.][A-Za-z]{2,}$", h)) && !endswith(h, ".test") && !endswith(h, ".example")])
    error_message = "Provide three distinct owned DNS names for www, admin, api; test placeholders cannot be deployed."
  }
}

variable "network" { type = any }

variable "public_zone_id" { type = string }

variable "publish_dns" {
  type    = bool
  default = false
}
