package com.nexaluvia.api.controller.order;

import com.nexaluvia.api.config.StructuredApiLog;
import com.nexaluvia.api.security.CartOwnerResolver;
import com.nexaluvia.api.service.order.OrderConfirmationApplicationService;
import com.nexaluvia.api.service.order.OrderRequestValidator;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.Result;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("database")
public class OrderConfirmationController {
    private final OrderConfirmationApplicationService service;

    public OrderConfirmationController(OrderConfirmationApplicationService service) {
        this.service = service;
    }

    @PostMapping("/v1/orders")
    public ResponseEntity<Result> confirm(Authentication auth,
            @CookieValue(name = "cartId", required = false) String cookie,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @RequestBody OrderRequestValidator.Request request) {
        var result = service.confirm(CartOwnerResolver.resolve(auth, cookie), key, request);
        StructuredApiLog.orderConfirmation(result.orderNo(), result.statusCode());
        return ResponseEntity.status(HttpStatus.CREATED)
                .contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore()).body(result);
    }
}
