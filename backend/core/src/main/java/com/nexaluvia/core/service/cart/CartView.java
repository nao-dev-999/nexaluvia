package com.nexaluvia.core.service.cart;

import java.util.List;
import java.util.UUID;

public record CartView(UUID cartId, List<Item> items, long itemTotal, long couponDiscount,
        String couponCode, String couponErrorCode) {
    public static CartView empty() {
        return new CartView(null, List.of(), 0, 0, null, null);
    }

    public record Item(long cartItemId, String skuCode, String name, String imageKey,
            String color, String size, int amount, int quantity, boolean available,
            String unavailableCode, boolean returnable) {}
}
