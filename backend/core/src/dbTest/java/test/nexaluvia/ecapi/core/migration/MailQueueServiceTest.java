package test.nexaluvia.ecapi.core.migration;

import static org.junit.jupiter.api.Assertions.*;
import static test.nexaluvia.ecapi.core.constant.MailTemplateCode.*;

import jakarta.persistence.EntityManagerFactory;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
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
import test.nexaluvia.ecapi.core.component.OperationAuditContext;
import test.nexaluvia.ecapi.core.constant.MailTemplateCode;
import test.nexaluvia.ecapi.core.entity.MailQueue;
import test.nexaluvia.ecapi.core.repository.MailQueueRepository;
import test.nexaluvia.ecapi.core.service.MailQueueService;
import tools.jackson.databind.json.JsonMapper;

class MailQueueServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-29T07:00:00Z");
    private static final String PREFIX = "mail-test-" + UUID.randomUUID();
    private static final String TO = PREFIX + "@example.invalid";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate tx;
    private static MailQueueService mail;

    @BeforeAll
    static void setup() {
        MigrationMain.main(new String[0]);
        context = new AnnotationConfigApplicationContext(Config.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        mail = context.getBean(MailQueueService.class);
    }

    @AfterAll
    static void cleanup() {
        if (context != null) {
            try {
                if (jdbc != null) jdbc.update("DELETE FROM ec.mail_queue WHERE to_address = ?", TO);
            } finally {
                context.close();
            }
        }
    }

    @Test
    void registersPendingMailWithJsonSnapshotAndAudit() {
        var params = JSON.createObjectNode();
        params.put("name", "Fixture");
        params.putArray("items").add("item-1");
        long id = tx.execute(status -> {
            long result = mail.enqueue(ML0003, TO, params, "member:123", NOW);
            params.put("name", "Changed");
            return result;
        });
        var row = jdbc.queryForMap("""
                SELECT template_code, to_address, params::text AS json, jsonb_typeof(params) AS json_type,
                       status_code, retry_count, sent_at, version, created_by, updated_by, created_at, updated_at
                FROM ec.mail_queue WHERE mail_id = ?
                """, id);
        assertEquals("ML0003", row.get("template_code"));
        assertEquals(TO, row.get("to_address"));
        assertEquals("object", row.get("json_type"));
        var stored = JSON.readTree((String) row.get("json"));
        assertEquals("Fixture", stored.get("name").asText());
        assertEquals("item-1", stored.get("items").get(0).asText());
        assertEquals("10", row.get("status_code"));
        assertEquals(0, row.get("retry_count"));
        assertNull(row.get("sent_at"));
        assertEquals(1, row.get("version"));
        assertEquals("member:123", row.get("created_by"));
        assertEquals("member:123", row.get("updated_by"));
        assertEquals(NOW, ((Timestamp) row.get("created_at")).toInstant());
        assertEquals(NOW, ((Timestamp) row.get("updated_at")).toInstant());
    }

    @Test
    void acceptsAllDesignedTemplatesAndActorKinds() {
        var actors = new String[]{"guest", "admin:12", "BT0011", "AP0019", "member:34"};
        tx.executeWithoutResult(status -> {
            for (var template : MailTemplateCode.values()) {
                for (var actor : actors) {
                    long id = mail.enqueue(template, TO, JSON.createObjectNode(), actor, NOW);
                    assertEquals(actor, jdbc.queryForObject(
                            "SELECT created_by FROM ec.mail_queue WHERE mail_id = ?", String.class, id));
                }
            }
            status.setRollbackOnly();
        });
    }

    @Test
    void rollbackRemovesMailAndBusinessChangeTogether() {
        String name = PREFIX + "-rollback";
        long id = tx.execute(status -> {
            jdbc.update("""
                    INSERT INTO ec.categories(name,sort_no,is_active,created_by,updated_by)
                    VALUES (?,1,true,'test','test')
                    """, name);
            long result = mail.enqueue(ML0001, TO, JSON.createObjectNode(), "guest", NOW);
            status.setRollbackOnly();
            return result;
        });
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ec.mail_queue WHERE mail_id = ?", Integer.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ec.categories WHERE name = ?", Integer.class, name));
    }

    @Test
    void rejectsMissingAndReadOnlyTransactions() {
        assertThrows(IllegalTransactionStateException.class,
                () -> mail.enqueue(ML0001, TO, JSON.createObjectNode(), "guest", NOW));
        var read = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        read.setReadOnly(true);
        assertThrows(IllegalStateException.class, () -> read.executeWithoutResult(status ->
                mail.enqueue(ML0001, TO, JSON.createObjectNode(), "guest", NOW)));
    }

    @Test
    void rejectsInvalidRecipientAndActorWithoutExposingValues() {
        for (String recipient : new String[]{"", "a".repeat(255), "a@example.invalid\r\n"}) {
            var failure = assertThrows(IllegalArgumentException.class, () -> tx.executeWithoutResult(status ->
                    mail.enqueue(ML0001, recipient, JSON.createObjectNode(), "guest", NOW)));
            assertEquals("Invalid mail recipient", failure.getMessage());
        }
        var failure = assertThrows(IllegalArgumentException.class, () -> tx.executeWithoutResult(status ->
                mail.enqueue(ML0001, TO, JSON.createObjectNode(), "fixture-secret", NOW)));
        assertEquals("Invalid audit actor", failure.getMessage());
    }

    @Test
    void registrationFailureMarksBusinessTransactionRollbackOnly() {
        String name = PREFIX + "-failure";
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO ec.categories(name,sort_no,is_active,created_by,updated_by)
                    VALUES (?,1,true,'test','test')
                    """, name);
            try {
                mail.enqueue(ML0001, TO, JSON.createObjectNode(), "invalid", NOW);
            } catch (IllegalArgumentException expected) {
                // Even if the caller catches the failure, the transaction must not commit.
            }
        }));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ec.categories WHERE name = ?", Integer.class, name));
    }

    @Test
    void acceptsRecipientAtColumnBoundary() {
        String recipient = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63)
                + "." + "d".repeat(56) + ".test";
        assertEquals(254, recipient.length());
        tx.executeWithoutResult(status -> {
            assertTrue(mail.enqueue(ML0008, recipient, JSON.createObjectNode(), "member:1", NOW) > 0);
            status.setRollbackOnly();
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableJpaRepositories(basePackageClasses = MailQueueRepository.class)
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
            factory.setPackagesToScan(MailQueue.class.getPackageName());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory, DataSource dataSource) {
            var manager = new JpaTransactionManager(factory);
            manager.setDataSource(dataSource);
            return manager;
        }

        @Bean MailQueueService mailQueueService(MailQueueRepository repository) {
            return new MailQueueService(repository);
        }
    }
}
