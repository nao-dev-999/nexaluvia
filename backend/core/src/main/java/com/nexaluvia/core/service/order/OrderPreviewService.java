package com.nexaluvia.core.service.order;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.cart.CartReadService;
import java.time.Instant;
import org.springframework.transaction.annotation.Transactional;

/** The preview never consumes a coupon, points or inventory and never registers an order. */
public class OrderPreviewService {
    private final CartReadService carts;
    private final MemberRepository members;
    private final CheckoutPricing pricing;

    public OrderPreviewService(CartReadService carts, MemberRepository members, CheckoutPricing pricing) {
        this.carts = carts;
        this.members = members;
        this.pricing = pricing;
    }

    @Transactional(readOnly = true)
    public CheckoutPricing.Quote preview(CartOwner owner, String postalCode, int requestedPoints, Instant now) {
        var cart = carts.checkout(owner, now);
        int balance = owner.memberId() == null ? 0 : members.findPointBalance(owner.memberId())
                .orElseThrow(() -> new BusinessException("E0002"));
        return pricing.quote(cart, postalCode, requestedPoints, balance);
    }
}
