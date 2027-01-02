package com.nexaluvia.api.controller.order;

import com.nexaluvia.api.security.CartOwnerResolver;
import com.nexaluvia.api.service.order.CheckoutApplicationService;
import com.nexaluvia.api.validation.ValidationOrder;
import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.ShippingPolicy;
import jakarta.validation.Valid;
import java.util.List;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("database")
public class CheckoutController {
    private final CheckoutApplicationService service;

    public CheckoutController(CheckoutApplicationService service) {
        this.service = service;
    }

    @PostMapping("/v1/orders/preview")
    public ResponseEntity<CheckoutPricing.Quote> preview(Authentication auth,
            @CookieValue(name = "cartId", required = false) String cookie, @Valid @RequestBody PreviewRequest request) {
        return response(service.preview(CartOwnerResolver.resolve(auth, cookie), request.postalCode(),
                request.pointUsed() == null ? 0 : request.pointUsed()));
    }

    @PostMapping("/v1/shipping-options/search")
    public ResponseEntity<ShippingResponse> shipping(Authentication auth,
            @CookieValue(name = "cartId", required = false) String cookie, @Valid @RequestBody ShippingRequest request) {
        var options = service.shippingOptions(CartOwnerResolver.resolve(auth, cookie), request.postalCode());
        return response(new ShippingResponse(options.items(), options.deliveryDates().stream()
                .map(java.time.LocalDate::toString).toList(), options.deliverySlots()));
    }

    public record ShippingResponse(List<ShippingPolicy.Option> items, List<String> deliveryDates,
            List<String> deliverySlots) {}

    private static <T> ResponseEntity<T> response(T body) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore()).body(body);
    }

    public record PreviewRequest(
            @NotNull(message = "V0009") @Pattern(regexp = ShippingPolicy.METHOD_CODE, message = "V0009")
            String shippingMethodCode,
            @NotNull(message = "V0001") @Pattern(regexp = "[0-9]{7}", message = "V0004")
            @ValidationOrder({"V0001", "V0004"}) String postalCode,
            @Min(value = 0, message = "V0006") @Max(value = 999999999, message = "V0006") Integer pointUsed) {}

    public record ShippingRequest(
            @NotNull(message = "V0001") @Pattern(regexp = "[0-9]{7}", message = "V0004")
            @ValidationOrder({"V0001", "V0004"}) String postalCode) {}
}
