package com.nexaluvia.api.controller.order;

import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.service.order.OrderDetailApplicationService;
import com.nexaluvia.core.exception.BusinessException;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderDetailController {
    private final OrderDetailApplicationService service;

    public OrderDetailController(OrderDetailApplicationService service) {
        this.service = service;
    }

    @GetMapping("/v1/orders/{id}")
    public ResponseEntity<OrderDetailResponse> detail(Authentication auth, @PathVariable("id") String id) {
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof SessionPrincipal principal)
                || principal.administrator()) throw new BusinessException("E0002");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore()).body(OrderDetailResponse.from(service.detail(principal.id(), id)));
    }
}
