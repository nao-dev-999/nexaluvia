package com.nexaluvia.core.service;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.LoginLockRepository;
import com.nexaluvia.core.repository.LoginLockRepository.AccountType;
import com.nexaluvia.core.repository.LoginLockRepository.LockRow;

/** AUTH02 for AP0023/AP0027. No HTTP, password calculation, MFA verification or session creation. */
public final class LoginLockService {
    private static final int MAX_FAILURES = 10;
    private static final Duration LOCK_PERIOD = Duration.ofMinutes(30);

    public enum Outcome {
        INVALID_PASSWORD, INVALID_OTP, OTP_REQUIRED, AUTHENTICATED
    }

    public enum Decision {
        ALLOWED(null), INVALID_CREDENTIALS("E4001"), LOCKED("E4002"),
        INVALID_OTP("E4005"), OTP_REQUIRED(null), AUTHENTICATED(null);

        private final String errorCode;

        Decision(String errorCode) {
            this.errorCode = errorCode;
        }

        public String errorCode() {
            return errorCode;
        }
    }

    private final LoginLockRepository repository;
    private final TransactionTemplate write;
    private final Clock clock;

    /** The JpaTransactionManager and repositories must share the same primary EntityManagerFactory. */
    public LoginLockService(LoginLockRepository repository, PlatformTransactionManager manager, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
        this.write = new TransactionTemplate(Objects.requireNonNull(manager));
        this.write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Caller supplies the version read with the credentials from the primary DB.
     * Missing/inactive accounts require the AP0023 dummy comparison outside this service.
     * Expired locks are cleared and committed before any bcrypt computation.
     */
    public Decision beginAttempt(AccountType type, long id, int credentialVersion) {
        return attempt(type, id, credentialVersion, null);
    }

    /**
     * Call after verification outside a transaction. Only an authenticated result permits
     * session creation. Return errors as values to commit failure count before the API rejects.
     * A changed credential version fails closed; never accept a stale password or MFA result.
     */
    public Decision completeAttempt(AccountType type, long id, int credentialVersion, Outcome outcome) {
        return attempt(type, id, credentialVersion, Objects.requireNonNull(outcome));
    }

    private Decision attempt(AccountType type, long id, int credentialVersion, Outcome outcome) {
        Objects.requireNonNull(type);
        if (id <= 0 || credentialVersion <= 0) throw new IllegalArgumentException("Invalid account reference");
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Login lock attempt requires a non-transactional caller");
        }
        try {
            return Objects.requireNonNull(write.execute(status -> {
                repository.configureLockTimeout();
                var row = repository.findForUpdate(type, id);
                if (row.isEmpty() || !row.get().active() || row.get().version() != credentialVersion) {
                    return Decision.INVALID_CREDENTIALS;
                }
                return decide(type, id, row.get(), outcome);
            }));
        } catch (DataAccessException failure) {
            throw mapLockFailure(failure);
        }
    }

    private Decision decide(AccountType type, long id, LockRow row, Outcome outcome) {
        Instant now = clock.instant();
        if (row.lockedUntil() != null && row.lockedUntil().isAfter(now)) {
            return Decision.LOCKED;
        }
        int count = row.failCount();
        boolean expired = row.lockedUntil() != null;
        if (expired) count = 0;
        if (count < 0 || count >= MAX_FAILURES) {
            // An inconsistent stored state must never be accepted as a successful login.
            throw new BusinessException("E0008");
        }
        if (outcome == null || outcome == Outcome.OTP_REQUIRED) {
            if (expired) update(type, id, 0, null, now, "guest");
            return outcome == null ? Decision.ALLOWED : Decision.OTP_REQUIRED;
        }
        if (outcome == Outcome.AUTHENTICATED) {
            if (count != 0 || expired) update(type, id, 0, null, now, type.actor(id));
            return Decision.AUTHENTICATED;
        }
        int next = count + 1;
        if (next == MAX_FAILURES) {
            update(type, id, next, now.plus(LOCK_PERIOD), now, "guest");
            return Decision.LOCKED;
        }
        update(type, id, next, null, now, "guest");
        return outcome == Outcome.INVALID_OTP ? Decision.INVALID_OTP : Decision.INVALID_CREDENTIALS;
    }

    private void update(AccountType type, long id, int count, Instant until, Instant now, String actor) {
        repository.update(type, id, count, until, now, actor);
    }

    /**
     * AP0027/AP0060: reset only within the same write transaction as the actual password change.
     * The repository flushes pending credential updates before the native update and refreshes the account.
     * The reset itself does not increment version. A rollback must undo both operations.
     */
    public void resetAfterPasswordChange(AccountType type, long id, String actor, Instant now) {
        Objects.requireNonNull(type);
        Objects.requireNonNull(now);
        if (id <= 0 || actor == null || actor.isBlank() || actor.length() > 40
                || actor.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid account or actor");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Password reset requires a write transaction");
        }
        try {
            repository.configureLockTimeout();
            if (repository.findForUpdate(type, id).isEmpty()) throw new BusinessException("E4001");
            repository.update(type, id, 0, null, now, actor);
        } catch (DataAccessException failure) {
            throw mapLockFailure(failure);
        }
    }

    private static RuntimeException mapLockFailure(DataAccessException failure) {
        if (failure instanceof PessimisticLockingFailureException) return new BusinessException("E0008");
        // PostgreSQL lock_timeout is 55P03, even when the persistence exception is not classified as a lock failure.
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "55P03".equals(sql.getSQLState())) {
                return new BusinessException("E0008");
            }
        }
        return failure;
    }
}
