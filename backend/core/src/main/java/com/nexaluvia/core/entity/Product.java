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
@Table(schema = "ec", name = "products")
@SQLRestriction("deleted_at IS NULL")
public class Product extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "product_code", length = 20, nullable = false)
    private String productCode;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "publish_code", length = 2, nullable = false)
    private String publishCode;

    @Column(name = "max_qty", nullable = false)
    private int maxQty;

    @Column(name = "is_returnable", nullable = false)
    private boolean returnable;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected Product() {}
}
