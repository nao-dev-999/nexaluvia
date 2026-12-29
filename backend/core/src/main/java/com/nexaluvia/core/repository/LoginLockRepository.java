package com.nexaluvia.core.repository;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import com.nexaluvia.core.entity.Admin;
import com.nexaluvia.core.entity.Member;

/** Shared lock operations delegated to the Spring Data JPA repositories. */
public class LoginLockRepository {
    public enum AccountType {
        MEMBER("member:"), ADMIN("admin:");

        private final String actorPrefix;

        AccountType(String actorPrefix) {
            this.actorPrefix = actorPrefix;
        }

        public String actor(long id) {
            return actorPrefix + id;
        }
    }

    public record LockRow(int failCount, Instant lockedUntil, int version, boolean active) {}

    private final MemberRepository members;
    private final AdminRepository admins;
    private final EntityManager entityManager;

    /** EntityManager must be a transaction-bound shared proxy from the same JPA factory. */
    public LoginLockRepository(MemberRepository members, AdminRepository admins, EntityManager entityManager) {
        this.members = Objects.requireNonNull(members);
        this.admins = Objects.requireNonNull(admins);
        this.entityManager = Objects.requireNonNull(entityManager);
    }

    public void configureLockTimeout() {
        // PostgreSQL transaction-local setting (equivalent to SET LOCAL), via JPA, not JDBC.
        entityManager.createNativeQuery("SELECT set_config('lock_timeout', '3s', true)").getSingleResult();
    }

    public Optional<LockRow> findForUpdate(AccountType type, long id) {
        return switch (type) {
            case MEMBER -> members.findByIdForUpdate(id).map(member -> new LockRow(
                    member.getLoginFailCount(), member.getLockedUntil(), member.getVersion(),
                    "20".equals(member.getStatusCode())));
            case ADMIN -> admins.findByIdForUpdate(id).map(admin -> new LockRow(
                    admin.getLoginFailCount(), admin.getLockedUntil(), admin.getVersion(), admin.isActive()));
        };
    }

    /** Caller owns the row lock and write transaction. No version change for the lock update. */
    public void update(AccountType type, long id, int count, Instant until, Instant now, String actor) {
        int changed = switch (type) {
            case MEMBER -> members.updateLoginLock(id, count, until, now, actor);
            case ADMIN -> admins.updateLoginLock(id, count, until, now, actor);
        };
        if (changed != 1) throw new IllegalStateException("Account lock update did not affect one row");

        // Refresh only the affected account. A bulk update bypasses the persistence context;
        // clearing the entire context could detach unrelated entities in a password reset transaction.
        Object account = switch (type) {
            case MEMBER -> entityManager.find(Member.class, id);
            case ADMIN -> entityManager.find(Admin.class, id);
        };
        if (account == null) throw new IllegalStateException("Updated account not found");
        entityManager.refresh(account);
    }
}
