package com.nexaluvia.core.service.cart;

import java.util.UUID;

/** Resolved by the API boundary; member identity always takes precedence over a guest cookie. */
public record CartOwner(Long memberId, UUID guestCartId) {
    public CartOwner {
        if (memberId != null) {
            if (memberId <= 0) throw new IllegalArgumentException("Invalid member");
            guestCartId = null;
        }
    }

    public String actor() {
        return memberId == null ? "guest" : "member:" + memberId;
    }
}
