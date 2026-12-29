package com.nexaluvia.core.service;

import static com.nexaluvia.core.service.PasswordService.AccountType.ADMIN;
import static com.nexaluvia.core.service.PasswordService.AccountType.MEMBER;
import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.nexaluvia.core.client.PasswordCompromiseChecker;
import com.nexaluvia.core.component.BusinessAppLog;
import com.nexaluvia.core.exception.BusinessException;

class PasswordServiceTest {
    private static final String FIXTURE = "FixtureTest42";
    private static final PasswordCompromiseChecker CLEAR = raw -> PasswordCompromiseChecker.Result.CLEAR;

    private static PasswordService service(PasswordCompromiseChecker checker) {
        return new PasswordService(PasswordService.bcrypt(4), checker, new Semaphore(4),
                Duration.ofSeconds(1), new SecureRandom());
    }

    @Test
    void newPasswordRequirementsForMemberAndAdminAndUpperBoundary() {
        assertFalse(PasswordService.validNewPassword(MEMBER, "Abc1234"));
        assertTrue(PasswordService.validNewPassword(MEMBER, "Abcd1234"));
        assertFalse(PasswordService.validNewPassword(ADMIN, "Abcdef12345"));
        assertTrue(PasswordService.validNewPassword(ADMIN, "Abcdef123456"));
        assertTrue(PasswordService.validNewPassword(ADMIN, "A1" + "x".repeat(62)));
        assertFalse(PasswordService.validNewPassword(ADMIN, "A1" + "x".repeat(63)));
        assertFalse(PasswordService.validNewPassword(MEMBER, "abcdefgh"));
        assertFalse(PasswordService.validNewPassword(MEMBER, "12345678"));
        assertFalse(PasswordService.validNewPassword(MEMBER, "日本語abc123"));
        assertFalse(PasswordService.validNewPassword(MEMBER, "ABC1234\n"));
        assertFalse(PasswordService.validNewPassword(MEMBER, null));
    }

    @Test
    void productionEncoderHasBcryptPrefixStrengthAndRandomSalt() {
        var passwords = new PasswordService(CLEAR);
        String first = passwords.prepareNewPassword(ADMIN, FIXTURE);
        String second = passwords.prepareNewPassword(ADMIN, FIXTURE);
        assertTrue(first.matches("\\{bcrypt\\}\\$2[aby]\\$10\\$[./A-Za-z0-9]{53}"));
        assertNotEquals(first, second);
        assertFalse(first.contains(FIXTURE));
        assertTrue(passwords.matches(FIXTURE, first));
        assertFalse(passwords.matches("WrongFixture42", first));
        assertTrue(first.length() < 255);
    }

    @Test
    void invalidOrCompromisedPasswordIsRejectedWithoutLeakingValue() {
        var called = new AtomicInteger();
        var passwords = service(raw -> {
            called.incrementAndGet();
            return PasswordCompromiseChecker.Result.COMPROMISED;
        });
        assertEquals("E4004", assertThrows(BusinessException.class,
                () -> passwords.prepareNewPassword(MEMBER, "abc")).code());
        assertEquals(0, called.get());
        var error = assertThrows(BusinessException.class,
                () -> passwords.prepareNewPassword(MEMBER, FIXTURE));
        assertEquals("E4004", error.code());
        assertFalse(error.getMessage().contains(FIXTURE));
        assertEquals(1, called.get());
    }

    @Test
    void unavailableLookupUsesDesignedWarningAndContinues() {
        var logger = (Logger) LoggerFactory.getLogger(BusinessAppLog.LOGGER);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var passwords = service(raw -> {
                throw new PasswordCompromiseChecker.UnavailableException();
            });
            String hash = passwords.prepareNewPassword(MEMBER, FIXTURE);
            assertTrue(passwords.matches(FIXTURE, hash));
            assertEquals(1, events.list.size());
            String message = events.list.getFirst().getFormattedMessage();
            assertTrue(message.contains("漏えいパスワードを確認できない"));
            assertFalse(message.contains(FIXTURE));
            assertFalse(message.contains(hash));
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void unexpectedCheckerFailureDoesNotSilentlyBypassValidation() {
        var passwords = service(raw -> { throw new IllegalStateException("Fixture failure"); });
        assertThrows(IllegalStateException.class, () -> passwords.prepareNewPassword(MEMBER, FIXTURE));
    }

    @Test
    void absentMalformedAndUnknownHashesUseDummyComparisonAndAlwaysReject() {
        var count = new AtomicInteger();
        var delegate = PasswordService.bcrypt(4);
        PasswordEncoder spy = new PasswordEncoder() {
            @Override public String encode(CharSequence raw) { return delegate.encode(raw); }
            @Override public boolean matches(CharSequence raw, String hash) {
                count.incrementAndGet();
                return delegate.matches(raw, hash);
            }
        };
        var passwords = new PasswordService(spy, CLEAR, new Semaphore(1),
                Duration.ZERO, new SecureRandom());
        assertFalse(passwords.matches(FIXTURE, null));
        assertFalse(passwords.matches(FIXTURE, "{noop}" + FIXTURE));
        assertFalse(passwords.matches(FIXTURE, "{bcrypt}invalid"));
        assertFalse(passwords.matches("あ".repeat(25), null));
        assertEquals(4, count.get());
    }

    @Test
    void legacyBcryptVerificationAndUpgradeDoNotApplyNewPolicy() {
        // The existing method is verified bcrypt; actual migration compatibility needs the PoC.
        String old = PasswordService.bcrypt(4).encode("legacy");
        var passwords = new PasswordService(PasswordService.bcrypt(5), CLEAR, new Semaphore(4),
                Duration.ofSeconds(1), new SecureRandom());
        assertTrue(passwords.matches("legacy", old));
        assertTrue(passwords.upgradeAfterAuthentication("wrong", old).isEmpty());
        String upgraded = passwords.upgradeAfterAuthentication("legacy", old).orElseThrow();
        assertTrue(upgraded.startsWith("{bcrypt}$2a$05$"));
        assertTrue(passwords.matches("legacy", upgraded));
        assertTrue(passwords.upgradeAfterAuthentication("legacy", upgraded).isEmpty());
        assertTrue(passwords.upgradeAfterAuthentication("legacy", "{noop}legacy").isEmpty());
    }

    @Test
    void disabledCredentialHashesAreIndependentAndNotUsableWithFixture() {
        var passwords = service(raw -> { throw new AssertionError("No external lookup allowed"); });
        String a = passwords.disabledCredentialHash();
        String b = passwords.disabledCredentialHash();
        assertNotEquals(a, b);
        assertTrue(a.startsWith("{bcrypt}"));
        assertFalse(passwords.matches(FIXTURE, a));
    }

    @Test
    void calculationSaturationReturnsUnavailableAndDoesNotLosePermit() {
        var permits = new Semaphore(1);
        var passwords = new PasswordService(PasswordService.bcrypt(4), CLEAR, permits,
                Duration.ZERO, new SecureRandom());
        permits.acquireUninterruptibly();
        try {
            assertEquals("E0008", assertThrows(BusinessException.class,
                    () -> passwords.matches(FIXTURE, null)).code());
            assertEquals(0, permits.availablePermits());
        } finally {
            permits.release();
        }
        assertFalse(passwords.matches(FIXTURE, null));
        assertEquals(1, permits.availablePermits());
    }

    @Test
    void interruptedCalculationPreservesInterruptFlag() {
        var passwords = service(CLEAR);
        Thread.currentThread().interrupt();
        try {
            assertEquals("E0008", assertThrows(BusinessException.class,
                    () -> passwords.matches(FIXTURE, null)).code());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void databaseTransactionIsRejectedBeforeExternalLookupOrBcrypt() {
        var passwords = service(raw -> { throw new AssertionError("Unexpected lookup"); });
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThrows(IllegalStateException.class, () -> passwords.prepareNewPassword(MEMBER, FIXTURE));
            assertThrows(IllegalStateException.class, () -> passwords.matches(FIXTURE, null));
            assertThrows(IllegalStateException.class, passwords::disabledCredentialHash);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }
}
