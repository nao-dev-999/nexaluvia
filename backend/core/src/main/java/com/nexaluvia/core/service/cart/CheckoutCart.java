package com.nexaluvia.core.service.cart;

import java.util.List;

/** Fresh, validated inputs for calculating an order quote. */
public record CheckoutCart(List<Line> items, long itemTotal, long couponDiscount) {
    public record Line(long skuId, int quantity, int amount, String skuCode, String productName,
            int priceWhenAdded) {}
}
