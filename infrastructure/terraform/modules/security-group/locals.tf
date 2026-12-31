locals {
  connections = {
    alb-www        = ["alb", "www", 3000]
    alb-admin      = ["alb", "admin", 3000]
    alb-api        = ["alb", "api", 8080]
    www-alb        = ["www", "alb", 8443]
    admin-alb      = ["admin", "alb", 8443]
    www-cache      = ["www", "cache", 6379]
    admin-cache    = ["admin", "cache", 6379]
    api-cache      = ["api", "cache", 6379]
    api-db         = ["api", "db", 5432]
    api-search     = ["api", "search", 443]
    batch-db       = ["batch", "db", 5432]
    batch-search   = ["batch", "search", 443]
    migration-db   = ["migration", "db", 5432]
    work-db        = ["work", "db", 5432]
    work-search    = ["work", "search", 443]
    rotation-db    = ["db-rotation", "db", 5432]
    synthetics-alb = ["synthetics", "alb", 443]
  }
}

locals {
  https_clients = toset(["www", "admin", "api", "batch", "migration", "work", "db-rotation", "synthetics"])
}

locals {
  resolver_ports = toset(["tcp", "udp"])
}
