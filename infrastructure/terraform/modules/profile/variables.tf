variable "environment" {
  type = string
  validation {
    condition     = contains(["dev", "test", "stg", "prod"], var.environment)
    error_message = "Use dev, test, stg or prod."
  }
}

variable "load_test" {
  type    = bool
  default = false
  validation {
    condition     = !var.load_test || var.environment == "stg"
    error_message = "Load-test sizing is allowed only in staging."
  }
}
