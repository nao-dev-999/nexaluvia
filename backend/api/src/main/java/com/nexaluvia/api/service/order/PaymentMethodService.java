package com.nexaluvia.api.service.order;

import com.nexaluvia.core.client.payment.PaymentCircuitBreaker;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class PaymentMethodService {
    public record Method(String methodCode, String name, boolean available) {}
    public record Methods(List<Method> items) {}

    private final PaymentCircuitBreaker circuit;

    public PaymentMethodService(PaymentCircuitBreaker circuit) {
        this.circuit = circuit;
    }

    public Methods methods() {
        return new Methods(List.of(new Method("10", "クレジットカード", circuit.available())));
    }
}
