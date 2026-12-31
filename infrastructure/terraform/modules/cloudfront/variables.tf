variable "aws_acm_certificate_validation_edge" { type = any }

variable "aws_lb_main" { type = any }

variable "aws_wafv2_web_acl_main" { type = any }

variable "bucket_names" { type = map(string) }

variable "hosts" {
  type = map(string)
  validation {
    condition     = toset(keys(var.hosts)) == toset(["www", "admin", "api"]) && length(distinct(values(var.hosts))) == 3 && alltrue([for h in values(var.hosts) : can(regex("^[A-Za-z0-9.-]+[.][A-Za-z]{2,}$", h)) && !endswith(h, ".test") && !endswith(h, ".example")])
    error_message = "Provide three distinct owned DNS names for www, admin, api; test placeholders cannot be deployed."
  }
}

variable "local_name" { type = any }

variable "ready_aws_lb_listener_main" { type = any }
