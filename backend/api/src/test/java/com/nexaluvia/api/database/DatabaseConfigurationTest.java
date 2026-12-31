package com.nexaluvia.api.database;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigurationTest {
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
