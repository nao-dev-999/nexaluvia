package com.nexaluvia.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.SQLRestriction;

@Getter
@Entity
@Table(schema = "ec", name = "carts")
@SQLRestriction("deleted_at IS NULL")
public class Cart extends AuditedEntity {
    @Id
    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "coupon_id")
    private Long couponId;

    @Column(name = "last_updated_at", nullable = false)
    private Instant lastUpdatedAt;

    protected Cart() {}

    public void touch(Instant now) {
        lastUpdatedAt = now;
    }
}
