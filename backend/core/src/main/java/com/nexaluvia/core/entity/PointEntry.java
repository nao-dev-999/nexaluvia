package com.nexaluvia.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(schema = "ec", name = "point_entries")
@SQLRestriction("deleted_at IS NULL")
public class PointEntry extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "point_entry_id")
    private Long pointEntryId;

    @Column(name = "member_id", nullable = false)
    private long memberId;

    @Column(name = "order_id")
    private Long orderId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "entry_code", nullable = false, length = 2)
    private String entryCode;

    @Column(name = "points", nullable = false)
    private int points;

    @Column(name = "remaining", nullable = false)
    private int remaining;

    @Column(name = "expires_at")
    private Instant expiresAt;

    protected PointEntry() {}

    private PointEntry(long memberId, long orderId, String entryCode, int points,
            int remaining, Instant expiresAt) {
        this.memberId = memberId;
        this.orderId = orderId;
        this.entryCode = entryCode;
        this.points = points;
        this.remaining = remaining;
        this.expiresAt = java.util.Objects.requireNonNull(expiresAt);
    }

    public static PointEntry used(long memberId, long orderId, int amount, Instant expiresAt) {
        requirePositive(amount);
        return new PointEntry(memberId, orderId, "20", -amount, 0, expiresAt);
    }

    public static PointEntry restored(long memberId, long orderId, int amount, Instant expiresAt) {
        requirePositive(amount);
        return new PointEntry(memberId, orderId, "40", amount, amount, expiresAt);
    }

    public void consume(int amount) {
        requirePositive(amount);
        if (amount > remaining) throw new IllegalArgumentException("Not enough remaining points");
        remaining -= amount;
    }

    private static void requirePositive(int amount) {
        if (amount <= 0) throw new IllegalArgumentException("Points must be positive");
    }
}
