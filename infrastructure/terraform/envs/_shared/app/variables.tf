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

variable "public_zone_id" { type = string }

variable "publish_dns" {
  type    = bool
  default = false
}

variable "account_id" { type = string }

variable "bucket_names" { type = map(string) }

variable "viewer_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.viewer_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify approved public IPv4 addresses."
  }
}

variable "webhook_cidrs" {
  type    = set(string)
  default = []
  validation {
    condition     = alltrue([for c in var.webhook_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    error_message = "Specify payment provider IPv4 addresses only."
  }
}

variable "waf_block" {
  type    = bool
  default = false
}

variable "enable_edge_s3_logs" {
  type    = bool
  default = false
}

variable "data_key_arn" { type = string }

variable "enable_guardduty_alerts" {
  type    = bool
  default = false
}

variable "enable_job_watch" {
  type    = bool
  default = false
}

variable "test_job_deadlines" {
  # [planned start minute JST, deadline minute JST, day of month (0 = daily)]
  type    = map(list(number))
  default = {}
  validation {
    condition     = alltrue([for k, v in var.test_job_deadlines : length(v) == 3 && try(v[0] >= 0 && v[0] < 1440 && v[1] >= 0 && v[1] <= 1440 && v[2] >= 0 && v[2] <= 31, false)])
    error_message = "Provide explicit three-value test deadline specifications."
  }
}

variable "enable_job_schedules" {
  type    = bool
  default = false
}

variable "test_job_cron" {
  type    = map(string)
  default = {}
  validation {
    condition     = alltrue([for k, v in var.test_job_cron : can(regex("^(0[1-9]|1[0-2])$", k)) && can(regex("^cron\\(", v))])
    error_message = "Specify approved test jobnet cron expressions by two-digit JN number."
  }
}

variable "environment" { type = string }

variable "config" { type = any }

variable "network" { type = any }

variable "endpoints" { type = any }

variable "hosts" {
  type = map(string)
  validation {
    condition     = toset(keys(var.hosts)) == toset(["www", "admin", "api"]) && length(distinct(values(var.hosts))) == 3 && alltrue([for h in values(var.hosts) : can(regex("^[A-Za-z0-9.-]+[.][A-Za-z]{2,}$", h)) && !endswith(h, ".test") && !endswith(h, ".example")])
    error_message = "Provide three distinct owned DNS names for www, admin, api; test placeholders cannot be deployed."
  }
}

variable "office_cidrs" { type = set(string) }

variable "images" {
  type = map(string)
  validation {
    condition     = alltrue([for k in ["www", "admin", "api"] : can(regex("@sha256:[a-f0-9]{64}$", var.images[k]))]) && alltrue([for image in values(var.images) : can(regex("@sha256:[a-f0-9]{64}$", image))])
    error_message = "Each application image must be pinned by its SHA-256 digest."
  }
}

variable "execution_role_arns" { type = map(string) }

variable "task_role_arns" { type = map(string) }

variable "secret_arns" {
  type    = map(map(string))
  default = {}
}

variable "enable_api_database" {
  type    = bool
  default = false
}

variable "alert_emails" {
  type    = set(string)
  default = []
}

variable "vpn_id" {
  type    = string
  default = null
}

variable "enable_operator_control" {
  type    = bool
  default = false
}

variable "enable_shutdown_schedule" {
  type    = bool
  default = false
}

variable "database_cluster_identifier" { type = string }

variable "screen_maintenance_secret_arn" {
  type    = string
  default = null
  validation {
    condition     = var.screen_maintenance_secret_arn == null ? true : can(regex("^arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:", var.screen_maintenance_secret_arn))
    error_message = "Use a dedicated maintenance-operator secret ARN."
  }
}

variable "enable_security_events" {
  type    = bool
  default = false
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
  validation {
    condition = (!var.synthetics.singapore_enabled || var.synthetics.enabled) && (!var.synthetics.enabled || (
      length(var.synthetics.top_text) > 0 && length(var.synthetics.product_text) > 0 &&
      can(regex("^/[A-Za-z0-9/_-]+$", var.synthetics.product_path)) && length(var.synthetics.admin_text) > 0
    ))
    error_message = "Enabled canaries require approved public product path and fixed text for all three pages."
  }
}

variable "enable_work_exec" {
  type    = bool
  default = false
}

variable "runtime_db_secret_arns" {
  type    = map(string)
  default = {}
}

# Only non-secret deployment metadata; the app root owns task revisions and images.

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
