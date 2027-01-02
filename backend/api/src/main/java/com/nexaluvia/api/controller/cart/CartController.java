package com.nexaluvia.api.controller.cart;

import com.nexaluvia.api.security.CartOwnerResolver;
import com.nexaluvia.api.service.cart.CartApplicationService;
import com.nexaluvia.api.validation.ValidationOrder;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CartOwner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("database")
public class CartController {
    private static final String CART_COOKIE = "cartId";
    private final CartApplicationService service;

    public CartController(CartApplicationService service) {
        this.service = service;
    }

    @GetMapping("/v1/cart")
    public ResponseEntity<CartResponse> get(Authentication auth,
            @CookieValue(name = CART_COOKIE, required = false) String cookie) {
        long start = System.nanoTime();
        var view = service.get(owner(auth, cookie));
        com.nexaluvia.api.config.StructuredApiLog.cartRead(view.items().size(),
                java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        return response(200).body(CartResponse.from(view));
    }

    @PostMapping("/v1/cart/items")
    public ResponseEntity<CartResponse> add(Authentication auth,
            @CookieValue(name = CART_COOKIE, required = false) String cookie, @Valid @RequestBody AddRequest request) {
        var result = service.add(owner(auth, cookie), request.skuCode(), request.quantity());
        var builder = response(201);
        if (result.newGuestCart()) {
            builder.header(HttpHeaders.SET_COOKIE, ResponseCookie.from(CART_COOKIE, result.cart().cartId().toString())
                    .httpOnly(true).secure(true).sameSite("Lax").path("/").maxAge(Duration.ofDays(30)).build().toString());
        }
        return builder.body(CartResponse.from(result.cart()));
    }

    @PatchMapping("/v1/cart/items/{id}")
    public ResponseEntity<CartResponse> change(Authentication auth,
            @CookieValue(name = CART_COOKIE, required = false) String cookie, @PathVariable("id") String id,
            @Valid @RequestBody QuantityRequest request) {
        var result = service.change(owner(auth, cookie), itemId(id), request.quantity());
        return response(200).body(CartResponse.from(result.cart()));
    }

    @DeleteMapping("/v1/cart/items/{id}")
    public ResponseEntity<CartResponse> delete(Authentication auth,
            @CookieValue(name = CART_COOKIE, required = false) String cookie, @PathVariable("id") String id) {
        var result = service.delete(owner(auth, cookie), itemId(id));
        return response(200).body(CartResponse.from(result.cart()));
    }

    @PostMapping("/v1/cart/coupon")
    public ResponseEntity<CouponResponse> coupon(Authentication auth, @Valid @RequestBody CouponRequest request) {
        var owner = CartOwnerResolver.resolve(auth, null);
        if (owner.memberId() == null) throw new BusinessException("E0002");
        return response(200).body(CouponResponse.from(service.applyCoupon(owner, request.couponCode()).cart()));
    }

    static CartOwner owner(Authentication auth, String cookie) {
        return CartOwnerResolver.resolve(auth, cookie);
    }

    static long itemId(String id) {
        try {
            if (id != null && id.matches("[0-9]+")) {
                long parsed = Long.parseLong(id);
                if (parsed > 0) return parsed;
            }
        } catch (NumberFormatException ignored) {
            // The individual IF specifies not found for an invalid cart item ID.
        }
        throw new BusinessException("E0004");
    }

    private static ResponseEntity.BodyBuilder response(int status) {
        return ResponseEntity.status(status).contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore());
    }

    public record CouponRequest(
            @Pattern(regexp = "[A-Za-z0-9-]{1,20}", message = "V0002") String couponCode) {}

    public record AddRequest(
            @NotNull(message = "V0001") @Pattern(regexp = "[A-Za-z0-9-]{1,20}", message = "V0002")
            @ValidationOrder({"V0001", "V0002"}) String skuCode,
            @NotNull(message = "V0001") @Min(value = 1, message = "V0006") @Max(value = 99, message = "V0006")
            @ValidationOrder({"V0001", "V0006"}) Integer quantity) {}
    public record QuantityRequest(
            @NotNull(message = "V0001") @Min(value = 1, message = "V0006") @Max(value = 99, message = "V0006")
            @ValidationOrder({"V0001", "V0006"}) Integer quantity) {}
}
