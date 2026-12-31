variable "bucket_prefix" { type = string }

variable "encryption_monitor" {
  type    = bool
  default = true
}

variable "account_id" { type = string }

variable "environment" { type = string }

variable "cidr" { type = string }

variable "nat_count" { type = number }

variable "office_cidrs" { type = set(string) }

variable "sftp_cidrs" { type = set(string) }

variable "cloudfront_sg_id" {
  type    = string
  default = null
}

variable "dns_resolver" {
  type = object({
    inbound_enabled = optional(bool, false)
    forward_domains = optional(set(string), [])
    office_dns_ips  = optional(set(string), [])
  })
  default = {}
  validation {
    condition = alltrue([for ip in var.dns_resolver.office_dns_ips : can(cidrnetmask("${ip}/32"))]) && (
      length(var.dns_resolver.forward_domains) == 0 || length(var.dns_resolver.office_dns_ips) >= 2
    ) && alltrue([for d in var.dns_resolver.forward_domains : can(regex("^[a-zA-Z0-9-]+([.][a-zA-Z0-9-]+)+[.]?$", d))])
    error_message = "Provide at least two approved IPv4 DNS servers and explicit corporate domains for forwarding."
  }
}

variable "vpn" {
  type = object({
    enabled              = optional(bool, false)
    customer_gateway_ip  = optional(string)
    customer_gateway_asn = optional(number)
    office_cidrs         = optional(set(string), [])
    static_routes_only   = optional(bool, false)
  })
  default = {}
  validation {
    condition = !var.vpn.enabled || (
      var.vpn.customer_gateway_ip != null &&
      var.vpn.customer_gateway_asn != null &&
      length(var.vpn.office_cidrs) > 0 &&
      alltrue([for c in var.vpn.office_cidrs : can(cidrnetmask(c)) && c != "0.0.0.0/0"])
    )
    error_message = "Enabled VPN requires an approved customer gateway IP, ASN and non-default office CIDRs."
  }
}
