package com.nexaluvia.core.migration;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.*;
import com.nexaluvia.core.service.AuthTokenService;
import com.nexaluvia.core.service.AuthTokenService.Owner;
import static com.nexaluvia.core.service.AuthTokenService.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class AuthTokenServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");
    private static AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private long id;

    @BeforeAll static void migrate() {
        MigrationMain.main(new String[0]);
        context = new AnnotationConfigApplicationContext(LoginLockServiceTest.Config.class);
    }
    @AfterAll static void close() { if (context != null) context.close(); }

    @BeforeEach void setup() {
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        id = jdbc.queryForObject("""
                INSERT INTO ec.members(email,full_name,status_code,created_by,updated_by,password_hash)
                VALUES (?, 'Fixture', '20', 'test', 'test', 'fixture') RETURNING member_id
                """, Long.class, UUID.randomUUID() + "@example.invalid");
    }
    @AfterEach void cleanup() {
        jdbc.update("DELETE FROM ec.auth_tokens WHERE member_id=?", id);
        jdbc.update("DELETE FROM ec.members WHERE member_id=?", id);
    }
    private AuthTokenService service(Instant time) {
        return new AuthTokenService(context.getBean(AuthTokenRepository.class),
                context.getBean(MemberRepository.class), context.getBean(AdminRepository.class),
                Clock.fixed(time, ZoneOffset.UTC));
    }

    @Test void issuanceReplacementExpiryAndRollback() {
        var service = service(NOW);
        var owner = new Owner(id, null);
        var first = tx.execute(status -> service.issue(owner, PASSWORD_RESET, "guest"));
        var second = tx.execute(status -> service.issue(owner, PASSWORD_RESET, "guest"));
        assertEquals(NOW.plusSeconds(1800), second.expiresAt());
        assertNotEquals(first.rawToken(), second.rawToken());
        assertEquals("IssuedToken[REDACTED]", second.toString());
        assertTrue(second.link(java.net.URI.create("https://example.invalid/reset")).toString().contains("#token="));
        assertEquals("E4003", assertThrows(BusinessException.class,
                () -> service.preview(first.rawToken(), PASSWORD_RESET)).code());
        assertEquals("E4003", assertThrows(BusinessException.class,
                () -> service.preview(second.rawToken(), EMAIL_CONFIRMATION)).code());
        assertEquals("E4003", assertThrows(BusinessException.class,
                () -> service(NOW.plusSeconds(1800)).preview(second.rawToken(), PASSWORD_RESET)).code());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ec.auth_tokens WHERE token_hash=?", Integer.class, second.rawToken()));
        tx.executeWithoutResult(status -> {
            assertEquals(owner, service.consume(second.rawToken(), PASSWORD_RESET, "guest"));
            status.setRollbackOnly();
        });
        assertEquals(owner, service.preview(second.rawToken(), PASSWORD_RESET));
        tx.execute(status -> service.consume(second.rawToken(), PASSWORD_RESET, "guest"));
        assertEquals("E4003", assertThrows(BusinessException.class,
                () -> service.preview(second.rawToken(), PASSWORD_RESET)).code());
    }

    @Test void concurrentUseAllowsExactlyOne() throws Exception {
        var service = service(NOW);
        var owner = new Owner(id, null);
        var token = tx.execute(status -> service.issue(owner, PASSWORD_RESET, "guest"));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            Callable<Boolean> consume = () -> {
                start.await();
                try {
                    tx.execute(status -> service.consume(token.rawToken(), PASSWORD_RESET, "guest"));
                    return true;
                } catch (BusinessException error) {
                    assertEquals("E4003", error.code());
                    return false;
                }
            };
            var a = executor.submit(consume);
            var b = executor.submit(consume);
            start.countDown();
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
    }

    @Test void confirmationExpiresAfter24Hours() {
        jdbc.update("UPDATE ec.members SET status_code='10' WHERE member_id=?", id);
        var service = service(NOW);
        var token = tx.execute(status -> service.issue(new Owner(id, null), EMAIL_CONFIRMATION, "guest"));
        assertEquals(NOW.plusSeconds(86400), token.expiresAt());
        assertEquals(new Owner(id, null), service.preview(token.rawToken(), EMAIL_CONFIRMATION));
    }
}
