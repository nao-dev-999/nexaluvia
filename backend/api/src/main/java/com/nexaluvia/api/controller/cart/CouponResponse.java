package com.nexaluvia.api.controller.cart;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nexaluvia.core.service.cart.CartView;
import java.util.List;
import java.util.UUID;

/** AP0012's individual IF uses the cart view without the returnability field. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record CouponResponse(UUID cartId, List<Item> items, long itemTotal, long couponDiscount,
        String couponCode, String couponErrorCode) {
    static CouponResponse from(CartView view) {
        return new CouponResponse(view.cartId(), view.items().stream().map(Item::from).toList(), view.itemTotal(),
                view.couponDiscount(), view.couponCode(), view.couponErrorCode());
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Item(long cartItemId, String skuCode, String name, String imageKey, String color, String size,
            int amount, int quantity, boolean available, String unavailableCode) {
        static Item from(CartView.Item item) {
            return new Item(item.cartItemId(), item.skuCode(), item.name(), item.imageKey(), item.color(), item.size(),
                    item.amount(), item.quantity(), item.available(), item.unavailableCode());
        }
    }
}
