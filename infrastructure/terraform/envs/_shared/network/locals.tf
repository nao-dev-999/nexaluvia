locals {
  name    = "ec-${var.environment}"
  subnets = {
    public-a = { az = 0, cidr = cidrsubnet(var.cidr, 8, 0), tier = "public" }
    public-c = { az = 1, cidr = cidrsubnet(var.cidr, 8, 1), tier = "public" }
    entry-a  = { az = 0, cidr = cidrsubnet(var.cidr, 8, 2), tier = "entry" }
    entry-c  = { az = 1, cidr = cidrsubnet(var.cidr, 8, 3), tier = "entry" }
    app-a    = { az = 0, cidr = cidrsubnet(var.cidr, 4, 1), tier = "app" }
    app-c    = { az = 1, cidr = cidrsubnet(var.cidr, 4, 2), tier = "app" }
    data-a   = { az = 0, cidr = cidrsubnet(var.cidr, 8, 64), tier = "data" }
    data-c   = { az = 1, cidr = cidrsubnet(var.cidr, 8, 65), tier = "data" }
  }
}

locals {
  resolver_directions = toset(concat(var.dns_resolver.inbound_enabled ? ["INBOUND"] : [], length(var.dns_resolver.forward_domains) > 0 ? ["OUTBOUND"] : []))
}
