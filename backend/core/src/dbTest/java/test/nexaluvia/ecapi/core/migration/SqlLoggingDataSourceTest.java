package test.nexaluvia.ecapi.core.migration;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import test.nexaluvia.ecapi.core.component.IntegrationLog;
import test.nexaluvia.ecapi.core.component.SqlLoggingDataSource;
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
        try (var connection = source.getConnection()) {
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
            assertEquals("SELECT", select.get("operation").asText());
            var update = mapper.readTree(logs.list.get(1).getFormattedMessage());
            assertEquals(0, update.get("rows").asInt());
            assertEquals("UPDATE", update.get("operation").asText());
            var failure = mapper.readTree(logs.list.get(2).getFormattedMessage());
            assertEquals("failure", failure.get("result").asText());
            assertEquals("42703", failure.get("sqlState").asText());
            assertEquals("ERROR", failure.get("level").asText());
            assertTrue(failure.get("rows").isNull());
            var slow = mapper.readTree(logs.list.get(3).getFormattedMessage());
            assertEquals("WARN", slow.get("level").asText());
            assertTrue(slow.get("elapsedMs").asLong() >= 1000);
            for (var event : logs.list) {
                assertFalse(event.getFormattedMessage().contains("fixture_"));
                assertFalse(event.getFormattedMessage().contains("fixture-private-value"));
                assertFalse(event.getFormattedMessage().contains("ec.categories"));
                assertFalse(event.getFormattedMessage().contains("pg_sleep"));
            }
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }
}
