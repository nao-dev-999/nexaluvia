package com.nexaluvia.core.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(schema = "ec", name = "auth_tokens")
@SQLRestriction("deleted_at IS NULL")
public class AuthToken extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "token_id")
    private Long tokenId;

    @Column(name = "token_hash", length = 64, nullable = false, updatable = false)
    private String tokenHash;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "purpose_code", length = 2, nullable = false, updatable = false)
    private String purposeCode;

    @Column(name = "member_id", updatable = false)
    private Long memberId;

    @Column(name = "admin_id", updatable = false)
    private Long adminId;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    protected AuthToken() {}

    public AuthToken(String hash, String purpose, Long memberId, Long adminId, Instant expiresAt) {
        if (hash == null || !hash.matches("[0-9a-f]{64}") || (memberId == null) == (adminId == null)
                || !("10".equals(purpose) || "20".equals(purpose))) {
            throw new IllegalArgumentException("Invalid auth token");
        }
        this.tokenHash = hash;
        this.purposeCode = purpose;
        this.memberId = memberId;
        this.adminId = adminId;
        this.expiresAt = java.util.Objects.requireNonNull(expiresAt);
    }

    public void consume(Instant now) {
        if (usedAt != null) throw new IllegalStateException("Token already used");
        usedAt = java.util.Objects.requireNonNull(now);
    }
}
