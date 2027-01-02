package com.nexaluvia.api.service.order;

import com.nexaluvia.api.service.cart.CartApplicationService;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.OrderPreviewService;
import com.nexaluvia.core.service.order.ShippingPolicy;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("database")
public class CheckoutApplicationService {
    private final OrderPreviewService orders;
    private final CartApplicationService carts;
    private final ShippingPolicy shipping;
    private final Clock clock;

    @Autowired
    public CheckoutApplicationService(OrderPreviewService orders, CartApplicationService carts, ShippingPolicy shipping) {
        this(orders, carts, shipping, Clock.systemUTC());
    }

    CheckoutApplicationService(OrderPreviewService orders, CartApplicationService carts, ShippingPolicy shipping, Clock clock) {
        this.orders = orders;
        this.carts = carts;
        this.shipping = shipping;
        this.clock = clock;
    }

    public CheckoutPricing.Quote preview(CartOwner owner, String postalCode, int points) {
        return orders.preview(owner, postalCode, points, clock.instant());
    }

    public ShippingPolicy.Options shippingOptions(CartOwner owner, String postalCode) {
        var now = clock.instant();
        var cart = carts.get(owner, now);
        return shipping.options(postalCode, cart.itemTotal() - cart.couponDiscount(), now);
    }
}
