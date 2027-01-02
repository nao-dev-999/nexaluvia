package com.nexaluvia.api.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import java.util.Map;

class CheckoutConfigurationTest {
    @Test void bindsDefaultsAndExternalPostalCodeSettingsWithoutLosingZeros() {
        try (var context = new AnnotationConfigApplicationContext()) {
            new ConfigDataApplicationContextInitializer().initialize(context);
            context.refresh();
            var binder = Binder.get(context.getEnvironment());
            var policy = binder.bind("nexaluvia.checkout", CheckoutProperties.class).get().shippingPolicy();
            assertEquals(1100, policy.fee("9070001", 6000));
            assertEquals(550, policy.fee("1000001", 4999));
            assertEquals(0, policy.fee("1000001", 5000));
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("checkoutOverrides",
                    Map.of("CHECKOUT_REMOTE_POSTAL_PREFIXES", "0123,0456789", "CHECKOUT_REMOTE_FEE", "1500")));
            policy = Binder.get(context.getEnvironment()).bind("nexaluvia.checkout", CheckoutProperties.class)
                    .get().shippingPolicy();
            assertEquals(1500, policy.fee("0123999", 6000));
            assertEquals(1500, policy.fee("0456789", 6000));
            assertEquals(0, policy.fee("0456780", 6000));
        }
    }
}
