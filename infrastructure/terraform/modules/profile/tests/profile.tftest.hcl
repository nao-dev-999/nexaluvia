run "development" {
  command = plan
  variables {
    environment = "dev"
  }
  assert {
    condition     = output.config.nat_count == 1 && output.config.db_count == 1 && output.config.shutdown && output.config.object_lock_days == 0
    error_message = "Development sizing differs from design."
  }
}
run "test_environment" {
  command = plan
  variables {
    environment = "test"
  }
  assert {
    condition     = output.config.backup_days == 7 && output.config.db_count == 2 && output.config.deletion_protection
    error_message = "Verification environment differs from design."
  }
}
run "staging_load" {
  command = plan
  variables {
    environment = "stg"
    load_test   = true
  }
  assert {
    condition     = output.config.api_max == 10 && output.config.db_count == 2 && !output.config.shutdown && !output.config.disaster_recovery
    error_message = "Staging load profile differs from design."
  }
}
run "production" {
  command = plan
  variables {
    environment = "prod"
  }
  assert {
    condition     = output.config.nat_count == 2 && output.config.backup_days == 35 && output.config.disaster_recovery && !output.config.shutdown
    error_message = "Production protections differ from design."
  }
}
