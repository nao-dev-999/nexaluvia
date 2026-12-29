package com.nexaluvia.core.service;

import static com.nexaluvia.core.repository.LoginLockRepository.AccountType.*;
import static com.nexaluvia.core.service.LoginLockService.Decision.*;
import static com.nexaluvia.core.service.LoginLockService.Outcome.INVALID_PASSWORD;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.LoginLockRepository;
import com.nexaluvia.core.repository.LoginLockRepository.LockRow;

class LoginLockServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");
    private final LoginLockRepository repository = mock(LoginLockRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final LoginLockService service = new LoginLockService(repository, manager, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void transaction() {
        when(manager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Test
    void tenthFailureCommitsLockAndReturnsE4002() {
        when(repository.findForUpdate(MEMBER, 1)).thenReturn(Optional.of(new LockRow(9, null, 2, true)));
        assertEquals(LOCKED, service.completeAttempt(MEMBER, 1, 2, INVALID_PASSWORD));
        verify(repository).update(MEMBER, 1, 10, NOW.plusSeconds(1800), NOW, "guest");
        verify(manager).commit(any());
        assertEquals("E4002", LOCKED.errorCode());
    }

    @Test
    void activeLockRejectsCorrectPasswordWithoutUpdating() {
        when(repository.findForUpdate(ADMIN, 1)).thenReturn(Optional.of(new LockRow(10, NOW.plusNanos(1), 2, true)));
        assertEquals(LOCKED, service.completeAttempt(ADMIN, 1, 2, LoginLockService.Outcome.AUTHENTICATED));
        verify(repository, never()).update(any(), anyLong(), anyInt(), any(), any(), any());
    }

    @Test
    void equalityAtExpiryClearsBeforePasswordCheck() {
        when(repository.findForUpdate(MEMBER, 1)).thenReturn(Optional.of(new LockRow(10, NOW, 2, true)));
        assertEquals(ALLOWED, service.beginAttempt(MEMBER, 1, 2));
        verify(repository).update(MEMBER, 1, 0, null, NOW, "guest");
    }

    @Test
    void otpRequiredLeavesFailuresAndInvalidOtpIncrements() {
        when(repository.findForUpdate(ADMIN, 1)).thenReturn(Optional.of(new LockRow(3, null, 2, true)));
        assertEquals(OTP_REQUIRED, service.completeAttempt(ADMIN, 1, 2, LoginLockService.Outcome.OTP_REQUIRED));
        verify(repository, never()).update(any(), anyLong(), anyInt(), any(), any(), any());
        assertEquals(INVALID_OTP, service.completeAttempt(ADMIN, 1, 2, LoginLockService.Outcome.INVALID_OTP));
        verify(repository).update(ADMIN, 1, 4, null, NOW, "guest");
        assertEquals("E4005", INVALID_OTP.errorCode());
    }

    @Test
    void successfulAuthenticationClearsFailuresWithVerifiedActor() {
        when(repository.findForUpdate(MEMBER, 1)).thenReturn(Optional.of(new LockRow(5, null, 2, true)));
        assertEquals(AUTHENTICATED, service.completeAttempt(MEMBER, 1, 2, LoginLockService.Outcome.AUTHENTICATED));
        verify(repository).update(MEMBER, 1, 0, null, NOW, "member:1");
    }

    @Test
    void missingInactiveAndChangedCredentialsFailClosed() {
        when(repository.findForUpdate(MEMBER, 1)).thenReturn(Optional.empty())
                .thenReturn(Optional.of(new LockRow(2, null, 2, false)))
                .thenReturn(Optional.of(new LockRow(2, null, 3, true)));
        for (int i = 0; i < 3; i++) {
            assertEquals(INVALID_CREDENTIALS, service.completeAttempt(MEMBER, 1, 2, LoginLockService.Outcome.AUTHENTICATED));
        }
        verify(repository, never()).update(any(), anyLong(), anyInt(), any(), any(), any());
        assertEquals("E4001", INVALID_CREDENTIALS.errorCode());
    }

    @Test
    void lockTimeoutMapsToE0008() {
        when(repository.findForUpdate(MEMBER, 1)).thenThrow(new CannotAcquireLockException("fixture"));
        assertEquals("E0008", assertThrows(BusinessException.class,
                () -> service.beginAttempt(MEMBER, 1, 2)).code());
        verify(manager).rollback(any());
    }

    @Test
    void transactionBoundaryRejectsMisuse() {
        assertThrows(IllegalStateException.class,
                () -> service.resetAfterPasswordChange(MEMBER, 1, "member:1", NOW));
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThrows(IllegalStateException.class, () -> service.beginAttempt(MEMBER, 1, 2));
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        verifyNoInteractions(repository);
    }
}
