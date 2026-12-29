package test.nexaluvia.ecapi.core.migration;

import static org.junit.jupiter.api.Assertions.*;
import static test.nexaluvia.ecapi.core.service.OperationAuditService.Operation.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import test.nexaluvia.ecapi.core.component.AuditTarget;
import test.nexaluvia.ecapi.core.component.BusinessAppLog;
import test.nexaluvia.ecapi.core.component.OperationAuditContext;
import test.nexaluvia.ecapi.core.entity.OperationLog;
import test.nexaluvia.ecapi.core.repository.OperationLogRepository;
import test.nexaluvia.ecapi.core.service.OperationAuditService;
import tools.jackson.databind.json.JsonMapper;

class OperationAuditServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-29T07:00:00Z");
    private static final String IP = "203.0.113.10";
    private static final String PREFIX = "audit-test-" + UUID.randomUUID();
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate tx;
    private static OperationAuditService audit;
    private static long admin;

    @BeforeAll
    static void setup() {
        MigrationMain.main(new String[0]);
        context = new AnnotationConfigApplicationContext(Config.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        audit = context.getBean(OperationAuditService.class);
        admin = jdbc.queryForObject("""
                INSERT INTO ec.admins(email,password_hash,name,role_code,is_active,created_by,updated_by)
                VALUES (?, 'fixture-unusable-hash', 'Fixture admin', '10', true, 'test', 'test')
                RETURNING admin_id
                """, Long.class, PREFIX + "@example.invalid");
    }

    @AfterAll
    static void cleanup() {
        if (context != null) {
            try {
                if (jdbc != null && admin > 0) {
                    jdbc.update("DELETE FROM ec.operation_logs WHERE admin_id = ?", admin);
                    jdbc.update("DELETE FROM ec.admins WHERE admin_id = ?", admin);
                    jdbc.update("DELETE FROM ec.categories WHERE name = ?", PREFIX);
                }
            } finally {
                context.close();
            }
        }
    }

    @Test
    void mutationAndAuditCommitTogetherWithJpaAuditColumns() {
        long id = tx.execute(status -> {
            long category = insertCategory(PREFIX);
            audit.recordMutation(admin, CATEGORY_CREATE, AuditTarget.id(category), IP, NOW);
            return category;
        });
        var row = jdbc.queryForMap("""
                SELECT admin_id, operation, target, ip_address, operated_at, version,
                       created_by, updated_by, created_at, updated_at
                FROM ec.operation_logs WHERE admin_id = ? AND operation = 'カテゴリ登録' AND target = ?
                """, admin, Long.toString(id));
        assertEquals(admin, ((Number) row.get("admin_id")).longValue());
        assertEquals(IP, row.get("ip_address"));
        assertEquals("admin:" + admin, row.get("created_by"));
        assertEquals("admin:" + admin, row.get("updated_by"));
        assertEquals(1, ((Number) row.get("version")).intValue());
        assertEquals(NOW, ((Timestamp) row.get("operated_at")).toInstant());
        assertEquals(NOW, ((Timestamp) row.get("created_at")).toInstant());
        assertEquals(NOW, ((Timestamp) row.get("updated_at")).toInstant());
    }

    @Test
    void foreignKeyFailureRollsBackBusinessChangeEvenIfCallerCatchesIt() {
        String name = "audit-rollback-" + UUID.randomUUID();
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(status -> {
            long category = insertCategory(name);
            try {
                audit.recordMutation(Long.MAX_VALUE, CATEGORY_CREATE, AuditTarget.id(category), IP, NOW);
            } catch (RuntimeException expected) {
                // The transactional service must have marked the surrounding transaction rollback-only.
            }
        }));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ec.categories WHERE name = ?", Integer.class, name));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ec.operation_logs WHERE admin_id = ?",
                Integer.class, Long.MAX_VALUE));
    }

    @Test
    void memberSearchAuditRecordsNamesNotValuesAndCommitsInReadOnlyCaller() {
        var read = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        read.setReadOnly(true);
        read.executeWithoutResult(status -> audit.recordStandalone(admin, MEMBER_SEARCH,
                AuditTarget.memberSearch(Set.of(AuditTarget.MemberCondition.EMAIL, AuditTarget.MemberCondition.FULL_NAME), 7),
                IP, NOW));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM ec.operation_logs
                WHERE admin_id = ? AND operation = '会員一覧取得' AND target = 'conditions=email,fullName;count=7'
                """, Integer.class, admin));
    }

    @Test
    void mutationCannotUseStandaloneOrMissingTransactionAndInvalidIpFails() {
        assertThrows(IllegalTransactionStateException.class,
                () -> audit.recordMutation(admin, CATEGORY_CREATE, AuditTarget.id(1), IP, NOW));
        assertThrows(IllegalArgumentException.class,
                () -> audit.recordStandalone(admin, CATEGORY_CREATE, AuditTarget.id(1), IP, NOW));
        assertThrows(IllegalArgumentException.class,
                () -> audit.recordStandalone(admin, MEMBER_DETAIL, AuditTarget.id(1), "fixture-secret", NOW));
        assertThrows(IllegalArgumentException.class,
                () -> audit.recordStandalone(admin, LOGIN, AuditTarget.id(admin + 1), IP, NOW));
    }

    @Test
    void businessLogIsEmittedOnlyOnCommitAndCapturesTrace() {
        var logger = (Logger) LoggerFactory.getLogger(BusinessAppLog.LOGGER);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        MDC.put("traceId", "a".repeat(32));
        MDC.put("apiId", "AP0050");
        try {
            tx.executeWithoutResult(status -> {
                BusinessAppLog.afterCommit(getClass(), BusinessAppLog.Event.ORDER_STATE,
                        AuditTarget.order("2701050000001237"));
                assertTrue(events.list.isEmpty());
                status.setRollbackOnly();
            });
            assertTrue(events.list.isEmpty());
            tx.executeWithoutResult(status -> {
                BusinessAppLog.afterCommit(getClass(), BusinessAppLog.Event.ORDER_STATE,
                        AuditTarget.order("2701050000001237"));
                assertTrue(events.list.isEmpty());
            });
            assertEquals(1, events.list.size());
            var json = JsonMapper.builder().build().readTree(events.list.getFirst().getFormattedMessage());
            assertEquals("app", json.get("logType").asText());
            assertEquals("INFO", json.get("level").asText());
            assertEquals("AP0050", json.get("apiId").asText());
            assertEquals("a".repeat(32), json.get("traceId").asText());
            assertEquals("2701050000001237", json.get("target").asText());
            assertTrue(json.get("error").isNull());
        } finally {
            MDC.remove("traceId");
            MDC.remove("apiId");
            logger.detachAppender(events);
            events.stop();
        }
    }

    private static long insertCategory(String name) {
        return jdbc.queryForObject("""
                INSERT INTO ec.categories(name,sort_no,is_active,created_by,updated_by)
                VALUES (?,1,true,'test','test') RETURNING category_id
                """, Long.class, name);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableJpaRepositories(basePackageClasses = OperationLogRepository.class)
    @EnableTransactionManagement
    @Import(OperationAuditContext.class)
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource(
                    MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                    MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                    MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"));
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan(OperationLog.class.getPackageName());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(java.util.Map.of("hibernate.hbm2ddl.auto", "validate"));
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory, DataSource dataSource) {
            var manager = new JpaTransactionManager(factory);
            manager.setDataSource(dataSource);
            return manager;
        }

        @Bean OperationAuditService operationAuditService(OperationLogRepository repository) {
            return new OperationAuditService(repository);
        }
    }
}
