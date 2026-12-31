package com.nexaluvia.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(schema = "ec", name = "prices")
@SQLRestriction("deleted_at IS NULL")
public class Price extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "price_id")
    private Long priceId;

    @Column(name = "sku_id", nullable = false)
    private Long skuId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "price_code", length = 2, nullable = false)
    private String priceCode;

    @Column(name = "amount", nullable = false)
    private int amount;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at")
    private Instant endAt;

    protected Price() {}
}
