package com.nexaluvia.api.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import org.springframework.jdbc.datasource.AbstractDataSource;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import tools.jackson.databind.json.JsonMapper;

/** Reads AWSCURRENT on every new physical connection, never on a pooled borrow. */
final class RotatingPostgresDataSource extends AbstractDataSource {
    private final String host;
    private final String secretId;
    private final SecretsManagerClient secrets;
    private final JsonMapper mapper;

    RotatingPostgresDataSource(String host, String secretId, SecretsManagerClient secrets, JsonMapper mapper) {
        if (!host.matches("[A-Za-z0-9.-]+") || !secretId.startsWith("arn:aws:secretsmanager:")) {
            throw new IllegalArgumentException("Invalid database connection configuration");
        }
        this.host = host;
        this.secretId = secretId;
        this.secrets = secrets;
        this.mapper = mapper;
    }

    @Override
    public Connection getConnection() throws SQLException {
        try {
            return connect();
        } catch (SQLException ex) {
            if (!"28P01".equals(ex.getSQLState())) {
                throw ex;
            }
            // Only credential rejection before any SQL: rotation may have just completed.
            return connect();
        }
    }

    private Connection connect() throws SQLException {
        Properties properties = settings();
        try {
            var secret = mapper.readTree(secrets.getSecretValue(r -> r.secretId(secretId)
                    .versionStage("AWSCURRENT")).secretString());
            if (!"ec_api".equals(secret.path("username").asString()) ||
                    !"ec".equals(secret.path("dbname").asString()) ||
                    !secret.path("password").isString() || secret.path("password").asString().isEmpty()) {
                throw new SQLException("Invalid API database credential", "08001");
            }
            properties.setProperty("user", "ec_api");
            properties.setProperty("password", secret.path("password").asString());
        } catch (RuntimeException ex) {
            // Do not propagate SDK or JSON errors that might contain credential data.
            throw new SQLException("API database credential unavailable", "08001");
        }
        try {
            return DriverManager.getConnection("jdbc:postgresql://" + host + ":5432/ec", properties);
        } catch (SQLException ex) {
            throw new SQLException("API database connection failed", ex.getSQLState());
        } finally {
            properties.remove("password");
        }
    }

    static Properties settings() {
        var properties = new Properties();
        properties.setProperty("sslmode", "verify-full");
        properties.setProperty("sslrootcert", "/opt/certs/global-bundle.pem");
        properties.setProperty("connectTimeout", "3");
        properties.setProperty("socketTimeout", "5");
        properties.setProperty("options", "-c statement_timeout=3000 -c lock_timeout=3000 -c idle_in_transaction_session_timeout=10000");
        return properties;
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLException("Explicit database credentials are not accepted", "08001");
    }
}
