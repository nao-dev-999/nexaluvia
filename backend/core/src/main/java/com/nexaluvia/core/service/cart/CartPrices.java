package com.nexaluvia.core.service.cart;

import com.nexaluvia.core.entity.Price;
import com.nexaluvia.core.service.catalog.PriceDisplayPolicy;
import java.time.Instant;
import java.util.List;

final class CartPrices {
    private CartPrices() {}
    static Integer current(List<Price> prices, Instant now) {
        var current = PriceDisplayPolicy.effective(prices.stream().map(p -> new PriceDisplayPolicy.Period(
                p.getPriceCode(), p.getAmount(), p.getStartAt(), p.getEndAt())).toList(), null, now);
        return current == null ? null : current.amount();
    }
}
