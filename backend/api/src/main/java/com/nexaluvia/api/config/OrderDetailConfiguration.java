package com.nexaluvia.api.config;

import com.nexaluvia.core.client.delivery.DeliveryGateway;
import com.nexaluvia.core.client.delivery.MockDeliveryGateway;
import com.nexaluvia.core.repository.OrderDetailRepository;
import com.nexaluvia.core.service.order.OrderDetailQueryService;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
public class OrderDetailConfiguration {
    @Bean
    OrderDetailRepository orderDetailRepository(DataSource source) {
        return new OrderDetailRepository(new JdbcTemplate(source));
    }

    @Bean
    OrderDetailQueryService orderDetailQueryService(OrderDetailRepository repository) {
        return new OrderDetailQueryService(repository);
    }

    @Bean
    DeliveryGateway deliveryGateway(Environment environment,
            @Value("${nexaluvia.delivery.mock-enabled:false}") boolean enabled) {
        return new MockDeliveryGateway(enabled && environment.acceptsProfiles(Profiles.of("local-development")));
    }
}
