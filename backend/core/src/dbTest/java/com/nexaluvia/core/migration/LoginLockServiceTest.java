package com.nexaluvia.core.migration;

import static com.nexaluvia.core.repository.LoginLockRepository.AccountType.*;
import static com.nexaluvia.core.service.LoginLockService.Decision.*;
import static com.nexaluvia.core.service.LoginLockService.Outcome.INVALID_PASSWORD;
import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.LoginLockRepository;
import com.nexaluvia.core.service.LoginLockService;

class LoginLockServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");
    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    private LoginLockService service;

    @BeforeAll
    static void migrate() {
        MigrationMain.main(new String[0]);
    }

    @BeforeEach
    void setUp() {
        var source = new DriverManagerDataSource(
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        var manager = new DataSourceTransactionManager(source);
        transaction = new TransactionTemplate(manager);
        service = new LoginLockService(new LoginLockRepository(jdbc), manager, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void parallelFailuresFromIndependentTransactionsAreNotLost() throws Exception {
        long id = member();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            var futures = new ArrayList<java.util.concurrent.Future<LoginLockService.Decision>>();
            for (int i = 0; i < 12; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return service.completeAttempt(MEMBER, id, 1, INVALID_PASSWORD);
                }));
            }
            start.countDown();
            int failures = 0;
            int locked = 0;
            for (var future : futures) {
                var decision = future.get(15, TimeUnit.SECONDS);
                if (decision == INVALID_CREDENTIALS) failures++;
                if (decision == LOCKED) locked++;
            }
            assertEquals(9, failures);
            assertEquals(3, locked);
            assertEquals(10, count("members", "member_id", id));
            assertEquals(1, version("members", "member_id", id));
            assertEquals(NOW.plusSeconds(1800), until("members", "member_id", id));
            assertEquals(LOCKED, service.completeAttempt(MEMBER, id, 1, LoginLockService.Outcome.AUTHENTICATED));
            assertEquals(10, count("members", "member_id", id));
        } finally {
            jdbc.update("DELETE FROM ec.members WHERE member_id = ?", id);
        }
    }

    @Test
    void adminExpiryOtpAndSuccessfulLoginPreserveVersion() {
        long id = admin();
        try {
            jdbc.update("UPDATE ec.admins SET login_fail_count=10, locked_until=? WHERE admin_id=?",
                    OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC), id);
            assertEquals(ALLOWED, service.beginAttempt(ADMIN, id, 1));
            assertEquals(0, count("admins", "admin_id", id));
            assertNull(until("admins", "admin_id", id));
            assertEquals(INVALID_OTP, service.completeAttempt(ADMIN, id, 1, LoginLockService.Outcome.INVALID_OTP));
            assertEquals(OTP_REQUIRED, service.completeAttempt(ADMIN, id, 1, LoginLockService.Outcome.OTP_REQUIRED));
            assertEquals(1, count("admins", "admin_id", id));
            assertEquals(AUTHENTICATED, service.completeAttempt(ADMIN, id, 1, LoginLockService.Outcome.AUTHENTICATED));
            assertEquals(0, count("admins", "admin_id", id));
            assertEquals(1, version("admins", "admin_id", id));
            assertEquals("admin:" + id, jdbc.queryForObject(
                    "SELECT updated_by FROM ec.admins WHERE admin_id=?", String.class, id));
        } finally {
            jdbc.update("DELETE FROM ec.admins WHERE admin_id = ?", id);
        }
    }

    @Test
    void passwordResetIsAtomicAndOldCredentialVersionCannotSucceed() {
        long id = member();
        try {
            assertEquals(INVALID_CREDENTIALS, service.completeAttempt(MEMBER, id, 1, INVALID_PASSWORD));
            transaction.executeWithoutResult(status -> {
                jdbc.update("UPDATE ec.members SET password_hash='new-fixture',version=version+1 WHERE member_id=?", id);
                service.resetAfterPasswordChange(MEMBER, id, "guest", NOW);
                status.setRollbackOnly();
            });
            assertEquals(1, count("members", "member_id", id));
            assertEquals(1, version("members", "member_id", id));
            transaction.executeWithoutResult(status -> {
                jdbc.update("UPDATE ec.members SET password_hash='new-fixture',version=version+1 WHERE member_id=?", id);
                service.resetAfterPasswordChange(MEMBER, id, "guest", NOW);
            });
            assertEquals(0, count("members", "member_id", id));
            assertEquals(2, version("members", "member_id", id));
            assertEquals(INVALID_CREDENTIALS, service.completeAttempt(MEMBER, id, 1, LoginLockService.Outcome.AUTHENTICATED));
            assertEquals(ALLOWED, service.beginAttempt(MEMBER, id, 2));
        } finally {
            jdbc.update("DELETE FROM ec.members WHERE member_id = ?", id);
        }
    }

    @Test
    void inactiveAndSoftDeletedAccountsDoNotMutateState() {
        long id = member();
        try {
            jdbc.update("UPDATE ec.members SET status_code='90' WHERE member_id=?", id);
            assertEquals(INVALID_CREDENTIALS, service.beginAttempt(MEMBER, id, 1));
            assertEquals(INVALID_CREDENTIALS, service.completeAttempt(MEMBER, id, 1, INVALID_PASSWORD));
            jdbc.update("UPDATE ec.members SET status_code='20', deleted_at=CURRENT_TIMESTAMP WHERE member_id=?", id);
            assertEquals(INVALID_CREDENTIALS, service.beginAttempt(MEMBER, id, 1));
            assertEquals(0, count("members", "member_id", id));
        } finally {
            jdbc.update("DELETE FROM ec.members WHERE member_id = ?", id);
        }
    }

    @Test
    void realPostgresqlLockTimeoutFailsClosed() throws Exception {
        long id = member();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transaction.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT member_id FROM ec.members WHERE member_id=? FOR UPDATE", Long.class, id);
                var waiting = executor.submit(() -> assertThrows(BusinessException.class,
                        () -> service.beginAttempt(MEMBER, id, 1)).code());
                try {
                    assertEquals("E0008", waiting.get(10, TimeUnit.SECONDS));
                } catch (Exception error) {
                    throw new AssertionError(error);
                }
            });
            assertEquals(0, count("members", "member_id", id));
        } finally {
            jdbc.update("DELETE FROM ec.members WHERE member_id = ?", id);
        }
    }

    private long member() {
        return jdbc.queryForObject("""
                INSERT INTO ec.members(email,full_name,status_code,created_by,updated_by,password_hash)
                VALUES (?, 'Fixture', '20', 'test', 'test', 'fixture') RETURNING member_id
                """, Long.class, UUID.randomUUID() + "@example.invalid");
    }

    private long admin() {
        return jdbc.queryForObject("""
                INSERT INTO ec.admins(email,password_hash,name,role_code,is_active,created_by,updated_by)
                VALUES (?, 'fixture', 'Fixture', '10', true, 'test', 'test') RETURNING admin_id
                """, Long.class, UUID.randomUUID() + "@example.invalid");
    }

    private int count(String table, String idColumn, long id) {
        return jdbc.queryForObject("SELECT login_fail_count FROM ec." + table + " WHERE " + idColumn + "=?",
                Integer.class, id);
    }

    private int version(String table, String idColumn, long id) {
        return jdbc.queryForObject("SELECT version FROM ec." + table + " WHERE " + idColumn + "=?",
                Integer.class, id);
    }

    private Instant until(String table, String idColumn, long id) {
        var result = jdbc.queryForObject("SELECT locked_until FROM ec." + table + " WHERE " + idColumn + "=?",
                (rs, row) -> rs.getObject(1, OffsetDateTime.class), id);
        return result == null ? null : result.toInstant();
    }
}
