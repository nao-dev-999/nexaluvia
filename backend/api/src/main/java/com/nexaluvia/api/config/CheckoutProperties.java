package com.nexaluvia.api.config;

import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.ShippingPolicy;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "nexaluvia.checkout")
public record CheckoutProperties(int standardFee, int remoteFee, int freeThreshold, int taxRate,
        String okinawaPostalPrefixes, String remotePostalPrefixes) {
    ShippingPolicy shippingPolicy() {
        var prefixes = Stream.concat(parse(okinawaPostalPrefixes).stream(), parse(remotePostalPrefixes).stream())
                .distinct().toList();
        if (parse(okinawaPostalPrefixes).isEmpty()) {
            throw new IllegalArgumentException("Okinawa postal code prefixes are required");
        }
        return new ShippingPolicy(standardFee, remoteFee, freeThreshold, prefixes);
    }

    CheckoutPricing pricing(ShippingPolicy shipping) {
        return new CheckoutPricing(shipping, taxRate);
    }

    private static List<String> parse(String value) {
        if (value == null || value.isBlank()) return List.of();
        return Arrays.stream(value.split(",", -1)).map(String::strip).toList();
    }
}
