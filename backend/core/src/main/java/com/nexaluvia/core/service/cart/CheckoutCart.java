package com.nexaluvia.core.service.cart;

import java.util.List;
import java.util.UUID;

/** Fresh, validated inputs for calculating an order quote and persisting order snapshots. */
public record CheckoutCart(List<Line> items, long itemTotal, long couponDiscount, UUID cartId, Long couponId) {
    public CheckoutCart(List<Line> items, long itemTotal, long couponDiscount) {
        this(items, itemTotal, couponDiscount, null, null);
    }

    public record Line(long skuId, int quantity, int amount, String skuCode, String productName,
            int priceWhenAdded, long cartItemId, boolean returnable, boolean couponEligible,
            String color, String size) {
        public Line(long skuId, int quantity, int amount, String skuCode, String productName, int priceWhenAdded) {
            this(skuId, quantity, amount, skuCode, productName, priceWhenAdded, skuId, false, true, null, null);
        }
    }
}
