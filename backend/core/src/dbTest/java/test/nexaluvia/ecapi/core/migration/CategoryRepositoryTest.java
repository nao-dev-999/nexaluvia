package test.nexaluvia.ecapi.core.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import test.nexaluvia.ecapi.core.component.IntegrationLog;
import test.nexaluvia.ecapi.core.component.RepositorySqlContext;
import test.nexaluvia.ecapi.core.component.SqlLogSequence;
import test.nexaluvia.ecapi.core.component.SqlLoggingDataSource;
import tools.jackson.databind.json.JsonMapper;
import org.hibernate.Session;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import test.nexaluvia.ecapi.core.entity.Category;
import test.nexaluvia.ecapi.core.repository.CategoryRepository;
import test.nexaluvia.ecapi.core.repository.CategoryRow;
import test.nexaluvia.ecapi.core.service.CategoryQueryService;

class CategoryRepositoryTest {

    @Test
    void validatesMappingAndLoadsOnlyNonDeletedRows() {
        MigrationMain.main(new String[0]);
        var source = new DriverManagerDataSource(
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"));
        var config = new Configuration()
                .addAnnotatedClass(Category.class)
                .setProperty("hibernate.hbm2ddl.auto", "validate");
        config.getProperties().put("hibernate.connection.datasource", new SqlLoggingDataSource(source));
        try (var factory = config.buildSessionFactory(); var session = factory.openSession()) {
            var tx = session.beginTransaction();
            try {
                long active = insert(session, null, true, false);
                long inactive = insert(session, active, false, false);
                long hidden = insert(session, inactive, true, false);
                long deleted = insert(session, null, true, true);
                long orphan = insert(session, deleted, true, false);
                var repositoryFactory = new JpaRepositoryFactory(session);
                repositoryFactory.addRepositoryProxyPostProcessor(new RepositorySqlContext());
                var repository = repositoryFactory.getRepository(CategoryRepository.class);
                var service = new CategoryQueryService(repository);
                var logger = (Logger) LoggerFactory.getLogger(IntegrationLog.DB_LOGGER);
                var logs = new ListAppender<ILoggingEvent>();
                logs.start();
                logger.addAppender(logs);
                MDC.put("traceId", "a".repeat(32));
                MDC.put("apiId", "AP0003");
                try (var scope = SqlLogSequence.open()) {
                    verifyQueries(service, active, inactive, hidden, deleted, orphan, logs);
                } finally {
                    MDC.remove("traceId");
                    MDC.remove("apiId");
                    logger.detachAppender(logs);
                    logs.stop();
                }
            } finally {
                tx.rollback();
            }
        }
    }

    private static void verifyQueries(CategoryQueryService service, long active, long inactive,
            long hidden, long deleted, long orphan, ListAppender<ILoggingEvent> logs) {
        var admin = service.findForAdmin();
        assertTrue(ids(admin).containsAll(List.of(active, inactive, hidden, orphan)));
        assertFalse(ids(admin).contains(deleted));
        assertEquals(new CategoryRow(active, null, "Test category", 1, true, 3),
                admin.stream().filter(row -> row.categoryId() == active).findFirst().orElseThrow());
        var customer = ids(service.findForCustomer());
        assertTrue(customer.contains(active));
        assertFalse(customer.stream().anyMatch(List.of(inactive, hidden, deleted, orphan)::contains));
        assertEquals(2, logs.list.size(), "one record per actual SELECT");
        var mapper = JsonMapper.builder().build();
        for (int i = 0; i < logs.list.size(); i++) {
            var event = logs.list.get(i);
            var log = mapper.readTree(event.getFormattedMessage());
            assertEquals(i + 1, log.get("sqlSequence").asLong());
            assertTrue(log.get("sql").asText().contains("ec.categories"));
            assertTrue(log.get("fetchElapsedMs").isIntegralNumber());
            assertEquals("db", log.get("logType").asText());
            assertEquals("CategoryRepository.findAllRows", log.get("sqlId").asText());
            assertEquals("SELECT", log.get("operation").asText());
            assertEquals("success", log.get("result").asText());
            assertEquals(admin.size(), log.get("rows").asInt());
            assertEquals("AP0003", log.get("apiId").asText());
            assertEquals("a".repeat(32), log.get("traceId").asText());
            assertTrue(log.get("sqlState").isNull());
            assertFalse(event.getFormattedMessage().contains("Test category"));
        }
        assertEquals(null, MDC.get("sqlId"));
    }

    private static long insert(Session session, Long parent, boolean active, boolean deleted) {
        return session.doReturningWork(connection -> {
            try (var statement = connection.prepareStatement("""
                    INSERT INTO ec.categories(parent_id,name,sort_no,is_active,version,
                        created_by,updated_by,deleted_at)
                    VALUES (?, 'Test category', 1, ?, 3, 'test', 'test',
                        CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END)
                    RETURNING category_id
                    """)) {
                statement.setObject(1, parent, java.sql.Types.BIGINT);
                statement.setBoolean(2, active);
                statement.setBoolean(3, deleted);
                try (var rows = statement.executeQuery()) {
                    assertTrue(rows.next());
                    return rows.getLong(1);
                }
            }
        });
    }

    private static List<Long> ids(List<CategoryRow> rows) {
        return rows.stream().map(CategoryRow::categoryId).toList();
    }
}
