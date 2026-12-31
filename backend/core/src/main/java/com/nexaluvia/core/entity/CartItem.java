package com.nexaluvia.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.SQLRestriction;

@Getter
@Entity
@Table(schema = "ec", name = "cart_items")
@SQLRestriction("deleted_at IS NULL")
public class CartItem extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "cart_item_id")
    private Long cartItemId;

    @Column(name = "cart_id", nullable = false)
    private UUID cartId;

    @Column(name = "sku_id", nullable = false)
    private Long skuId;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "price_when_added", nullable = false)
    private int priceWhenAdded;

    protected CartItem() {}

    public CartItem(UUID cartId, long skuId, int quantity, int amount) {
        this.cartId = cartId;
        this.skuId = skuId;
        addQuantity(quantity, amount);
    }

    public void addQuantity(int quantity, int amount) {
        changeQuantity(quantity);
        priceWhenAdded = amount;
    }

    public void changeQuantity(int quantity) {
        if (quantity < 1 || quantity > 99) throw new IllegalArgumentException("Invalid quantity");
        this.quantity = quantity;
    }

    public void remove(String actor, Instant now) {
        markDeleted(actor, now);
    }
}
