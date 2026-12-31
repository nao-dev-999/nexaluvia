package com.nexaluvia.core.service.cart;

import java.util.List;
import java.util.UUID;

/** Redis cache contains identity and quantities only, never display prices or stock. */
public record CartSnapshot(UUID cartId, Long couponId, int version, List<Item> items) {
    public CartSnapshot {
        items = List.copyOf(items);
    }

    public record Item(long cartItemId, long skuId, int quantity) {}
}
