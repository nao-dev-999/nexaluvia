package com.nexaluvia.api.controller.order;

import com.nexaluvia.api.service.order.PaymentMethodService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentMethodController {
    private final PaymentMethodService service;

    public PaymentMethodController(PaymentMethodService service) {
        this.service = service;
    }

    @GetMapping("/v1/payment-methods")
    public ResponseEntity<PaymentMethodService.Methods> methods() {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore()).body(service.methods());
    }
}
