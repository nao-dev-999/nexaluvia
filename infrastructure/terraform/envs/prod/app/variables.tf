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

variable "public_zone_id" { type = string }

variable "viewer_cidrs" {
  type    = set(string)
  default = []
}

variable "webhook_cidrs" {
  type    = set(string)
  default = []
}

variable "waf_block" {
  type    = bool
  default = false
}

variable "alert_emails" {
  type    = set(string)
  default = []
}

variable "enable_shutdown_schedule" {
  type    = bool
  default = false
}

variable "publish_dns" {
  type    = bool
  default = false
}

variable "enable_job_schedules" {
  type    = bool
  default = false
}

variable "test_job_cron" {
  type    = map(string)
  default = {}
}

variable "enable_edge_s3_logs" {
  type    = bool
  default = false
}

variable "enable_guardduty_alerts" {
  type    = bool
  default = false
}

variable "enable_job_watch" {
  type    = bool
  default = false
}

variable "test_job_deadlines" {
  type    = map(list(number))
  default = {}
}

variable "enable_accounting_approval" {
  type    = bool
  default = false
}

variable "enable_business_metrics" {
  type    = bool
  default = false
}

variable "login_failure_threshold" {
  type    = number
  default = null
}

variable "browser_error_threshold" {
  type    = number
  default = null
}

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
}

variable "enable_security_events" {
  type    = bool
  default = false
}

variable "enable_operator_control" {
  type    = bool
  default = false
}

variable "enable_work_exec" {
  type    = bool
  default = false
}

variable "enable_api_database" {
  type    = bool
  default = false
}

variable "screen_maintenance_secret_arn" {
  type    = string
  default = null
}

variable "account_id" {
  type = string
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "AWS account ID must be 12 digits."
  }
}

variable "state_bucket" {
  type = string
}

variable "deletion_protection" {
  type     = bool
  nullable = false
  validation {
    condition     = var.deletion_protection
    error_message = "Invalid deletion_protection for this environment."
  }
}

variable "task_count" {
  type     = number
  nullable = false
  validation {
    condition     = var.task_count >= 1 && floor(var.task_count) == var.task_count
    error_message = "Invalid task_count for this environment."
  }
}

variable "www_cpu" {
  type     = number
  nullable = false
  validation {
    condition     = contains([512, 1024, 2048, 4096], var.www_cpu)
    error_message = "Invalid www_cpu for this environment."
  }
}

variable "api_cpu" {
  type     = number
  nullable = false
  validation {
    condition     = contains([512, 1024, 2048, 4096], var.api_cpu)
    error_message = "Invalid api_cpu for this environment."
  }
}

variable "www_max" {
  type     = number
  nullable = false
  validation {
    condition     = var.www_max >= var.task_count && floor(var.www_max) == var.www_max
    error_message = "Invalid www_max for this environment."
  }
}

variable "api_max" {
  type     = number
  nullable = false
  validation {
    condition     = var.api_max >= var.task_count && floor(var.api_max) == var.api_max
    error_message = "Invalid api_max for this environment."
  }
}

variable "shutdown" {
  type     = bool
  nullable = false
  validation {
    condition     = !var.shutdown
    error_message = "Invalid shutdown for this environment."
  }
}

variable "checkout" {
  description = "Non-secret checkout configuration; postal codes/prefixes are strings to preserve leading zeros."
  type        = object({
    standard_fee            = optional(number, 550)
    remote_fee              = optional(number, 1100)
    free_threshold          = optional(number, 5000)
    tax_rate                = optional(number, 10)
    okinawa_postal_prefixes = optional(list(string), ["900", "901", "902", "903", "904", "905", "906", "907"])
    remote_postal_prefixes  = optional(list(string), [])
  })
  default = {}
}
