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
@Table(schema = "ec", name = "inventories")
@SQLRestriction("deleted_at IS NULL")
public class Inventory extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "inventory_id")
    private Long inventoryId;

    @Column(name = "sku_id", nullable = false)
    private Long skuId;

    @Column(name = "stock_qty", nullable = false)
    private int stockQty;

    @Column(name = "allocated_qty", nullable = false)
    private int allocatedQty;

    protected Inventory() {}
}
