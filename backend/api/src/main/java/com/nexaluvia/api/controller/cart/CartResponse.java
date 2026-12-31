package com.nexaluvia.api.controller.cart;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexaluvia.core.service.cart.CartView;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record CartResponse(UUID cartId, List<Item> items, long itemTotal, long couponDiscount,
        String couponCode, String couponErrorCode) {
    static CartResponse from(CartView view) {
        return new CartResponse(view.cartId(), view.items().stream().map(Item::from).toList(), view.itemTotal(),
                view.couponDiscount(), view.couponCode(), view.couponErrorCode());
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Item(long cartItemId, String skuCode, String name, String imageKey, String color, String size,
            int amount, int quantity, boolean available, String unavailableCode,
            @JsonProperty("isReturnable") boolean returnable) {
        static Item from(CartView.Item item) {
            return new Item(item.cartItemId(), item.skuCode(), item.name(), item.imageKey(), item.color(), item.size(),
                    item.amount(), item.quantity(), item.available(), item.unavailableCode(), item.returnable());
        }
    }
}
