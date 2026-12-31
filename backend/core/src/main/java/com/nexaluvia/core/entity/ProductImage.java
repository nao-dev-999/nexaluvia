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
@Table(schema = "ec", name = "product_images")
@SQLRestriction("deleted_at IS NULL")
public class ProductImage extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "image_id")
    private Long imageId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "s3_key", length = 255, nullable = false)
    private String s3Key;

    @Column(name = "alt_text", length = 120)
    private String altText;

    @Column(name = "sort_no", nullable = false)
    private int sortNo;

    protected ProductImage() {}
}
