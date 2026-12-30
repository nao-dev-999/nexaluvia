variable "aws_route_table_main" { type = any }

variable "aws_vpc_main" { type = any }

variable "local_name" { type = any }

variable "local_subnets" { type = any }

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
