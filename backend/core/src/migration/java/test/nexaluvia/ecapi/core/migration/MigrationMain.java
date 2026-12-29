package test.nexaluvia.ecapi.core.migration;

import org.flywaydb.core.Flyway;

public final class MigrationMain {

    private MigrationMain() {
    }

    public static void main(String[] args) {
        Flyway flyway = configuredFlyway();
        flyway.migrate();
        flyway.validate();
    }

    static Flyway configuredFlyway() {
        return Flyway.configure()
                .dataSource(requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                        requiredEnv("NEXALUVIA_MIGRATION_USER"),
                        requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"))
                .schemas("ec")
                .defaultSchema("ec")
                .createSchemas(true)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .validateOnMigrate(true)
                .load();
    }

    static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable missing: " + name);
        }
        return value;
    }
}
