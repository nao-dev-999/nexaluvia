package com.nexaluvia.core.migration;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import com.nexaluvia.core.component.IntegrationLog;
import com.nexaluvia.core.component.SqlLogSequence;
import com.nexaluvia.core.component.SqlLoggingDataSource;
import tools.jackson.databind.json.JsonMapper;

class SqlLoggingDataSourceTest {
    @Test
    void logsRealJdbcRowsFailureAndSlowQueryWithoutValues() throws Exception {
        MigrationMain.main(new String[0]);
        var source = new SqlLoggingDataSource(new DriverManagerDataSource(
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD")));
        var logger = (Logger) LoggerFactory.getLogger(IntegrationLog.DB_LOGGER);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        var mapper = JsonMapper.builder().build();
        try (var scope = SqlLogSequence.open(); var connection = source.getConnection()) {
            try (var statement = connection.prepareStatement("SELECT ? FROM generate_series(1, 2)")) {
                statement.setString(1, "fixture-private-value");
                try (var result = statement.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals("fixture-private-value", result.getString(1));
                    assertTrue(result.next());
                    assertFalse(result.next());
                }
            }
            try (var statement = connection.createStatement()) {
                assertEquals(0, statement.executeUpdate("UPDATE ec.categories SET sort_no = 1 WHERE false"));
                assertThrows(SQLException.class, () -> statement.executeQuery("SELECT fixture_nonexistent_column"));
                try (var result = statement.executeQuery("SELECT pg_sleep(1.05)")) {
                    assertTrue(result.next());
                    assertFalse(result.next());
                }
            }
            assertEquals(4, logs.list.size());
            var select = mapper.readTree(logs.list.get(0).getFormattedMessage());
            assertEquals(2, select.get("rows").asInt());
            assertEquals("SELECT", select.get("operation").asString());
            assertEquals("SELECT ? FROM generate_series(?, ?)", select.get("sql").asString());
            assertTrue(select.get("fetchElapsedMs").isIntegralNumber());
            assertTrue(select.get("fetchElapsedMs").asLong() >= 0);
            var update = mapper.readTree(logs.list.get(1).getFormattedMessage());
            assertEquals(0, update.get("rows").asInt());
            assertEquals("UPDATE", update.get("operation").asString());
            assertEquals("UPDATE ec.categories SET sort_no = ? WHERE ?", update.get("sql").asString());
            assertTrue(update.get("fetchElapsedMs").isNull());
            var failure = mapper.readTree(logs.list.get(2).getFormattedMessage());
            assertEquals("failure", failure.get("result").asString());
            assertEquals("42703", failure.get("sqlState").asString());
            assertEquals("ERROR", failure.get("level").asString());
            assertTrue(failure.get("rows").isNull());
            assertEquals("SELECT fixture_nonexistent_column", failure.get("sql").asString());
            assertTrue(failure.get("fetchElapsedMs").isNull());
            var slow = mapper.readTree(logs.list.get(3).getFormattedMessage());
            assertEquals("WARN", slow.get("level").asString());
            assertTrue(slow.get("elapsedMs").asLong() >= 1000);
            assertEquals("SELECT pg_sleep(?)", slow.get("sql").asString());
            for (int i = 0; i < logs.list.size(); i++) {
                String message = logs.list.get(i).getFormattedMessage();
                assertEquals(i + 1, mapper.readTree(message).get("sqlSequence").asLong());
                assertFalse(message.contains("fixture-private-value"));
            }
            try (var statement = connection.createStatement();
                    var result = statement.executeQuery("SELECT 'fixture-private-literal' /* fixture-private-comment */")) {
                assertTrue(result.next());
                assertEquals("fixture-private-literal", result.getString(1));
                // Closing before next() returns false must still log the rows read.
            }
            assertEquals(5, logs.list.size());
            var partial = mapper.readTree(logs.list.get(4).getFormattedMessage());
            assertEquals(5, partial.get("sqlSequence").asLong());
            assertEquals(1, partial.get("rows").asLong());
            assertEquals("SELECT ?", partial.get("sql").asString());
            assertFalse(logs.list.get(4).getFormattedMessage().contains("fixture-private"));
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }

    @Test
    void capturesCursorFetchTimeSeparatelyAndKeepsExecutionOrder() throws Exception {
        MigrationMain.main(new String[0]);
        var source = new SqlLoggingDataSource(new DriverManagerDataSource(
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD")));
        var logger = (Logger) LoggerFactory.getLogger(IntegrationLog.DB_LOGGER);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        var mapper = JsonMapper.builder().build();
        try (var scope = SqlLogSequence.open(); var connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try (var first = connection.prepareStatement("SELECT pg_sleep(0.04), g FROM generate_series(1, 4) g");
                    var second = connection.prepareStatement("SELECT 1")) {
                first.setFetchSize(1);
                try (var rows = first.executeQuery()) {
                    assertTrue(rows.next());
                    assertTrue(second.execute());
                    try (var secondRows = second.getResultSet()) {
                        assertTrue(secondRows.next());
                        assertFalse(secondRows.next());
                    }
                    assertTrue(rows.next());
                    assertTrue(rows.next());
                    assertTrue(rows.next());
                    assertFalse(rows.next());
                }
            } finally {
                connection.rollback();
            }
            assertEquals(2, logs.list.size());
            var firstEmitted = mapper.readTree(logs.list.get(0).getFormattedMessage());
            var secondEmitted = mapper.readTree(logs.list.get(1).getFormattedMessage());
            assertEquals(2, firstEmitted.get("sqlSequence").asLong());
            assertEquals(1, secondEmitted.get("sqlSequence").asLong());
            assertEquals(4, secondEmitted.get("rows").asLong());
            assertTrue(secondEmitted.get("fetchElapsedMs").asLong() >= 50,
                    "cursor must fetch additional rows after executeQuery");
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
        assertNull(SqlLogSequence.next());
    }
}
