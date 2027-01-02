package com.nexaluvia.api.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class OrderDetailConfigurationTest {
    private final OrderDetailConfiguration configuration = new OrderDetailConfiguration();

    @Test
    void deliveryMockRequiresExplicitEnableAndLocalDevelopment() {
        var environment = new MockEnvironment();
        assertNull(configuration.deliveryGateway(environment, true).status("10", "TRACK"));
        environment.setActiveProfiles("local-development");
        assertNull(configuration.deliveryGateway(environment, false).status("10", "TRACK"));
        var mock = configuration.deliveryGateway(environment, true);
        assertNotNull(mock.status("10", "TRACK"));
        assertNull(mock.status("10", ""));
        assertNull(mock.status("99", "TRACK"));
    }
}
