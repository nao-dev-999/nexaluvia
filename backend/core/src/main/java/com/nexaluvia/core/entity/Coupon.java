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
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(schema = "ec", name = "coupons")
public class Coupon extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "coupon_id")
    private Long couponId;
    @Column(name = "coupon_code", nullable = false, length = 20)
    private String couponCode;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "discount_code", nullable = false, length = 2)
    private String discountCode;
    @Column(name = "discount_value", nullable = false)
    private int discountValue;
    @Column(name = "min_amount", nullable = false)
    private int minAmount;
    @Column(name = "usage_limit")
    private Integer usageLimit;
    @Column(name = "used_count", nullable = false)
    private int usedCount;
    @Column(name = "start_at", nullable = false)
    private Instant startAt;
    @Column(name = "end_at", nullable = false)
    private Instant endAt;
    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Coupon() {}
}
