package com.nexaluvia.api.config;

import com.nexaluvia.core.client.payment.PaymentCircuitBreaker;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.service.cart.CartReadService;
import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.OrderPreviewService;
import com.nexaluvia.core.service.order.ShippingPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CheckoutProperties.class)
public class CheckoutConfiguration {
    @Bean
    ShippingPolicy shippingPolicy(CheckoutProperties properties) {
        return properties.shippingPolicy();
    }

    @Bean
    CheckoutPricing checkoutPricing(CheckoutProperties properties, ShippingPolicy shipping) {
        return properties.pricing(shipping);
    }

    @Bean
    PaymentCircuitBreaker paymentCircuitBreaker() {
        return new PaymentCircuitBreaker();
    }

    @Bean
    @Profile("database")
    OrderPreviewService orderPreviewService(CartReadService carts, MemberRepository members, CheckoutPricing pricing) {
        return new OrderPreviewService(carts, members, pricing);
    }
}
