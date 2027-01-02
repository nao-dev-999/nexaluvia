package com.nexaluvia.api.security;

import com.nexaluvia.core.service.cart.CartOwner;
import java.util.UUID;
import org.springframework.security.core.Authentication;

/** Only the trusted member session or a valid guest UUID determines cart ownership. */
public final class CartOwnerResolver {
    private CartOwnerResolver() {}

    public static CartOwner resolve(Authentication auth, String cookie) {
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof SessionPrincipal principal
                && !principal.administrator()) {
            return new CartOwner(principal.id(), null);
        }
        UUID id = null;
        if (cookie != null && cookie.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            id = UUID.fromString(cookie);
        }
        return new CartOwner(null, id);
    }
}
