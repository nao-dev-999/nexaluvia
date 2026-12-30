package com.nexaluvia.api.database;

import java.sql.SQLException;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Emit actual samples for the classified CloudWatch metric filters. */
final class DatabaseMetrics {
    private static final Logger LOG = LoggerFactory.getLogger("nexaluvia.db");
    private final HikariDataSource writer;
    private final HikariDataSource reader;

    DatabaseMetrics(HikariDataSource writer, HikariDataSource reader) {
        this.writer = writer;
        this.reader = reader;
    }

    @Scheduled(fixedDelay = 15000)
    void pools() {
        sample(writer);
        sample(reader);
    }

    private static void sample(HikariDataSource pool) {
        var stats = pool.getHikariPoolMXBean();
        if (stats != null) {
            metric("DbPoolUsagePercent", 100.0 * stats.getActiveConnections() / pool.getMaximumPoolSize());
            metric("DbPoolWaitingCount", stats.getThreadsAwaitingConnection());
        }
    }

    @Scheduled(fixedDelay = 60000)
    void database() {
        try (var connection = writer.getConnection(); var statement = connection.createStatement()) {
            try (var result = statement.executeQuery("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock'
                    """)) {
                if (result.next()) {
                    metric("DbLockWaitingCount", result.getLong(1));
                }
            }
            try (var result = statement.executeQuery("""
                    SELECT age(datfrozenxid) FROM pg_database WHERE datname = current_database()
                    """)) {
                if (result.next()) {
                    metric("DbTransactionAge", result.getLong(1));
                }
            }
        } catch (SQLException ex) {
            // Missing samples must stay missing; do not emit fabricated zero values.
            LOG.warn("{\"logType\":\"db\",\"level\":\"WARN\",\"event\":\"database_metrics_unavailable\"}");
        }
    }

    private static void metric(String name, double value) {
        LOG.info("{\"logType\":\"db\",\"level\":\"INFO\",\"metric\":\"{}\",\"value\":{}}", name, value);
    }
}
