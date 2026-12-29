package com.nexaluvia.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@DynamicUpdate
@Table(schema = "ec", name = "admins")
@SQLRestriction("deleted_at IS NULL")
public class Admin extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "admin_id")
    private Long adminId;

    @Column(name = "email", length = 254, nullable = false)
    private String email;

    @Column(name = "password_hash", length = 255, nullable = false)
    private String passwordHash;

    // Updated only through the version-preserving repository query, never through dirty checking.
    @Column(name = "login_fail_count", nullable = false, insertable = false, updatable = false)
    private int loginFailCount;

    @Column(name = "locked_until", insertable = false, updatable = false)
    private Instant lockedUntil;

    @Column(name = "mfa_secret", length = 255)
    private String mfaSecret;

    @Column(name = "name", length = 80, nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "role_code", length = 2, nullable = false)
    private String roleCode;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "disabled_at")
    private Instant disabledAt;

    protected Admin() {
    }

    /** Only encrypted ciphertext prepared by TotpService may be persisted. */
    public void changeMfaSecret(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank() || ciphertext.length() > 255) {
            throw new IllegalArgumentException("Invalid encrypted MFA secret");
        }
        mfaSecret = ciphertext;
    }

    /** Caller provides a hash prepared by PasswordService, never a raw password. */
    public void changePasswordHash(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank() || encodedPassword.length() > 255) {
            throw new IllegalArgumentException("Invalid password hash");
        }
        passwordHash = encodedPassword;
    }
}
