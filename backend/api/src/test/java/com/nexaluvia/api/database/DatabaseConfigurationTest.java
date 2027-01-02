package com.nexaluvia.api.database;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import java.util.Map;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigurationTest {
    @Test
    void registersDatabaseConfigurationWithoutAnActiveProfile() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles();
            context.register(ApiDatabaseConfiguration.class);
            // Registration must not depend on an opt-in profile, including before connecting to the DB.
            assertTrue(context.containsBeanDefinition("apiDatabaseConfiguration"));
        }
    }

    @Test
    void bindsDefaultYamlSettingsAndAppliesThemToBothPools() {
        try (var context = configurationContext(Map.of())) {
            var properties = Binder.get(context.getEnvironment())
                    .bind("nexaluvia.datasource", ApiDatabaseProperties.class).get();
            var source = ApiDatabaseConfiguration.localSource("example-only");
            var writer = ApiDatabaseConfiguration.poolConfig("writer", properties.writer().maximumPoolSize(),
                    false, source, properties.hikari());
            var reader = ApiDatabaseConfiguration.poolConfig("reader", properties.reader().maximumPoolSize(),
                    true, source, properties.hikari());
            assertEquals(10, writer.getMaximumPoolSize());
            assertEquals(10, writer.getMinimumIdle());
            assertFalse(writer.isReadOnly());
            assertEquals(5, reader.getMaximumPoolSize());
            assertEquals(5, reader.getMinimumIdle());
            assertTrue(reader.isReadOnly());
            for (var pool : java.util.List.of(writer, reader)) {
                assertEquals(1000, pool.getConnectionTimeout());
                assertEquals(500, pool.getValidationTimeout());
                assertEquals(1800000, pool.getMaxLifetime());
                assertEquals(120000, pool.getKeepaliveTime());
                assertEquals(10000, pool.getLeakDetectionThreshold());
            }
            assertEquals("validate", context.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"));
            assertEquals("1s", context.getEnvironment().getProperty("spring.data.redis.timeout"));
            assertEquals("1s", context.getEnvironment().getProperty("spring.data.redis.connect-timeout"));
            var factory = new ApiDatabaseConfiguration().entityManagerFactory(source, "validate");
            assertEquals("validate", factory.getJpaPropertyMap().get("hibernate.hbm2ddl.auto"));
            assertThrows(IllegalArgumentException.class,
                    () -> new ApiDatabaseConfiguration().entityManagerFactory(source, "update"));
        }
    }

    @Test
    void bindsLegacyEnvironmentOverridesAndLocalProfile() {
        var overrides = Map.<String, Object>of("DB_WRITER_URL", "writer.example.test",
                "DB_READER_URL", "reader.example.test", "DB_WRITER_POOL_SIZE", "12",
                "DB_READER_POOL_SIZE", "7");
        try (var context = configurationContext(overrides)) {
            var properties = Binder.get(context.getEnvironment())
                    .bind("nexaluvia.datasource", ApiDatabaseProperties.class).get();
            assertEquals("writer.example.test", properties.writer().host());
            assertEquals("reader.example.test", properties.reader().host());
            assertEquals(12, properties.writer().maximumPoolSize());
            assertEquals(7, properties.reader().maximumPoolSize());
            assertThrows(IllegalArgumentException.class,
                    () -> ApiDatabaseConfiguration.poolConfig("writer", 0, false,
                            ApiDatabaseConfiguration.localSource("example-only"), properties.hikari()));
        }
        try (var context = configurationContext(overrides, "local-development")) {
            var properties = Binder.get(context.getEnvironment())
                    .bind("nexaluvia.datasource", ApiDatabaseProperties.class).get();
            assertEquals(2, properties.writer().maximumPoolSize());
            assertEquals(2, properties.reader().maximumPoolSize());
        }
    }

    private static AnnotationConfigApplicationContext configurationContext(Map<String, Object> overrides,
            String... profiles) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().setActiveProfiles(profiles);
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("testOverrides", overrides));
        new ConfigDataApplicationContextInitializer().initialize(context);
        context.refresh();
        return context;
    }

    @Test
    void readerScopeIsRestrictedAndClearedAfterFailure() {
        assertFalse(CustomerReadRouting.readerSelected());
        assertThrows(IllegalArgumentException.class, () -> CustomerReadRouting.read("AP0001", () -> 1));
        assertEquals(Boolean.TRUE, CustomerReadRouting.read("AP0003", CustomerReadRouting::readerSelected));
        assertThrows(IllegalStateException.class, () -> CustomerReadRouting.read("AP0002", () -> {
            throw new IllegalStateException("test");
        }));
        assertFalse(CustomerReadRouting.readerSelected());
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThrows(IllegalStateException.class, () -> CustomerReadRouting.read("AP0003", () -> 1));
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    @Test
    void localDatabaseUsesOnlyTheComposeDestination() {
        var source = (org.springframework.jdbc.datasource.DriverManagerDataSource)
                ApiDatabaseConfiguration.localSource("example-only");
        assertEquals("jdbc:postgresql://postgres:5432/nexaluvia?sslmode=disable", source.getUrl());
        assertEquals("ec_migration", source.getUsername());
        assertThrows(IllegalArgumentException.class, () -> ApiDatabaseConfiguration.localSource(" "));
    }

    @Test
    void postgresUsesVerifiedTlsAndBoundedTimeouts() {
        var values = RotatingPostgresDataSource.settings();
        assertEquals("verify-full", values.getProperty("sslmode"));
        assertEquals("/opt/certs/global-bundle.pem", values.getProperty("sslrootcert"));
        assertEquals("3", values.getProperty("connectTimeout"));
        assertEquals("5", values.getProperty("socketTimeout"));
        assertTrue(values.getProperty("options").contains("statement_timeout=3000"));
        assertTrue(values.getProperty("options").contains("idle_in_transaction_session_timeout=10000"));
        assertFalse(values.containsKey("password"));
    }
}
