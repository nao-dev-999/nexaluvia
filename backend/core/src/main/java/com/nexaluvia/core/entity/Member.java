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
@Table(schema = "ec", name = "members")
@SQLRestriction("deleted_at IS NULL")
public class Member extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "email", length = 254, nullable = false)
    private String email;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    // Updated only through the version-preserving repository query, never through dirty checking.
    @Column(name = "login_fail_count", nullable = false, insertable = false, updatable = false)
    private int loginFailCount;

    @Column(name = "locked_until", insertable = false, updatable = false)
    private Instant lockedUntil;

    @Column(name = "full_name", length = 80, nullable = false)
    private String fullName;

    @Column(name = "phone", length = 15)
    private String phone;

    @Column(name = "terms_version", length = 20)
    private String termsVersion;

    @Column(name = "terms_agreed_at")
    private Instant termsAgreedAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status_code", length = 2, nullable = false)
    private String statusCode;

    // Version-preserving point balance mutations are performed by MemberRepository.
    @Column(name = "point_balance", nullable = false, insertable = false, updatable = false)
    private int pointBalance;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    protected Member() {
    }

    /** Caller provides a hash prepared by PasswordService, never a raw password. */
    public void changePasswordHash(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank() || encodedPassword.length() > 255) {
            throw new IllegalArgumentException("Invalid password hash");
        }
        passwordHash = encodedPassword;
    }
}
