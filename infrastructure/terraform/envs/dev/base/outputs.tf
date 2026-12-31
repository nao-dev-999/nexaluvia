output "network" {
  value = {
    vpc_id      = module.network.vpc_id
    subnets     = module.network.subnets
    entry_cidrs = module.network.entry_cidrs
    app_cidrs   = module.network.app_cidrs
    sg_ids      = module.network.sg_ids
  }
}

output "keys" { value = module.keys.keys }

output "execution_role_arns" { value = module.identity.execution_role_arns }

output "task_role_arns" { value = module.identity.task_role_arns }

output "vpn_id" { value = module.network.vpn_id }

output "replica_keys" { value = module.keys.replica_keys }

output "managed_secret_arns" { value = module.managed_secrets.arns }

output "resolver_inbound_ips" { value = module.network.resolver_inbound_ips }

output "vpn_tunnel_ips" { value = module.network.vpn_tunnel_ips }

output "release_role_arns" { value = module.access.release_role_arns }

output "drift_role_arn" { value = module.access.drift_role_arn }

output "runtime_db_secret_arns" { value = var.runtime_db_secret_arns }

output "app_release_role_arn" { value = module.access.app_release_role_arn }

output "infra_ci_role_arns" { value = module.access.infra_ci_role_arns }
