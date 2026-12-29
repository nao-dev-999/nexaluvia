package com.nexaluvia.core.repository;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** Explicit SQL: lock-only updates must not increment the JPA version. */
public class LoginLockRepository {
    public enum AccountType {
        MEMBER("ec.members", "member_id", "status_code = '20'", "member:"),
        ADMIN("ec.admins", "admin_id", "is_active = true", "admin:");

        private final String table;
        private final String id;
        private final String active;
        private final String actorPrefix;

        AccountType(String table, String id, String active, String actorPrefix) {
            this.table = table;
            this.id = id;
            this.active = active;
            this.actorPrefix = actorPrefix;
        }

        public String actor(long id) {
            return actorPrefix + id;
        }
    }

    public record LockRow(int failCount, Instant lockedUntil, int version, boolean active) {}

    private final JdbcTemplate jdbc;

    public LoginLockRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc);
    }

    public void configureLockTimeout() {
        jdbc.execute("SET LOCAL lock_timeout = '3s'");
    }

    /** SQL identifiers are exclusively fixed enum constants; no caller input is interpolated. */
    public Optional<LockRow> findForUpdate(AccountType type, long id) {
        String sql = "SELECT login_fail_count, locked_until, version, " + type.active
                + " AS account_active FROM " + type.table + " WHERE " + type.id
                + " = ? AND deleted_at IS NULL FOR UPDATE";
        return jdbc.query(sql, (rs, rowNum) -> {
            var until = rs.getObject("locked_until", OffsetDateTime.class);
            return new LockRow(rs.getInt("login_fail_count"), until == null ? null : until.toInstant(),
                    rs.getInt("version"), rs.getBoolean("account_active"));
        }, id).stream().findFirst();
    }

    /** Caller owns the row lock and write transaction; no credential or version change. */
    public void update(AccountType type, long id, int count, Instant until, Instant now, String actor) {
        String sql = "UPDATE " + type.table + " SET login_fail_count = ?, locked_until = ?,"
                + " updated_at = ?, updated_by = ? WHERE " + type.id + " = ? AND deleted_at IS NULL";
        int changed = jdbc.update(sql, ps -> {
            ps.setInt(1, count);
            if (until == null) ps.setNull(2, Types.TIMESTAMP_WITH_TIMEZONE);
            else ps.setObject(2, OffsetDateTime.ofInstant(until, ZoneOffset.UTC));
            ps.setObject(3, OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
            ps.setString(4, actor);
            ps.setLong(5, id);
        });
        if (changed != 1) throw new IllegalStateException("Account lock update did not affect one row");
    }
}
