package com.nexaluvia.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.SQLRestriction;

@Getter
@Entity
@Table(schema = "ec", name = "skus")
@SQLRestriction("deleted_at IS NULL")
public class Sku extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sku_id")
    private Long skuId;

    @Column(name = "sku_code", length = 20, nullable = false)
    private String skuCode;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "color", length = 40)
    private String color;

    @Column(name = "size", length = 40)
    private String size;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Sku() {}
}
