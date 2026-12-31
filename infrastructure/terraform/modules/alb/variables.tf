variable "aws_acm_certificate_validation_alb" { type = any }

variable "bucket_names" { type = map(string) }

variable "config" { type = any }

variable "enable_operator_control" {
  type    = bool
  default = false
}

variable "environment" { type = string }

variable "hosts" {
  type = map(string)
  validation {
    condition     = toset(keys(var.hosts)) == toset(["www", "admin", "api"]) && length(distinct(values(var.hosts))) == 3 && alltrue([for h in values(var.hosts) : can(regex("^[A-Za-z0-9.-]+[.][A-Za-z]{2,}$", h)) && !endswith(h, ".test") && !endswith(h, ".example")])
    error_message = "Provide three distinct owned DNS names for www, admin, api; test placeholders cannot be deployed."
  }
}

variable "local_canaries" { type = any }

variable "local_name" { type = any }

variable "local_services" { type = any }

variable "network" { type = any }

variable "office_cidrs" { type = set(string) }
