package com.nexaluvia.api.config;

import com.nexaluvia.core.client.payment.MockPaymentGateway;
import com.nexaluvia.core.client.payment.PaymentCircuitBreaker;
import com.nexaluvia.core.client.payment.PaymentGateway;
import com.nexaluvia.core.repository.CartRepository;
import com.nexaluvia.core.repository.CouponRepository;
import com.nexaluvia.core.repository.CustomerOrderRepository;
import com.nexaluvia.core.repository.InventoryRepository;
import com.nexaluvia.core.repository.MailQueueRepository;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.repository.OrderDetailsRepository;
import com.nexaluvia.core.repository.PointEntryRepository;
import com.nexaluvia.core.service.MailQueueService;
import com.nexaluvia.core.service.cart.CartReadService;
import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions;
import com.nexaluvia.core.service.order.OrderPolicy;
import com.nexaluvia.core.service.order.PointReservationService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
public class OrderConfirmationConfiguration {
    @Bean
    PaymentGateway paymentGateway(PaymentCircuitBreaker circuit, Environment environment,
            @Value("${nexaluvia.checkout.payment-mock-enabled:false}") boolean enabled) {
        // Never enable mock payments in an AWS/runtime deployment, even if the environment variable is set.
        return new MockPaymentGateway(enabled && environment.acceptsProfiles(Profiles.of("local-development")), circuit);
    }

    @Bean
    @Profile("database")
    OrderPolicy orderPolicy(@Value("${nexaluvia.checkout.terms-version:}") String terms,
            @Value("${nexaluvia.checkout.postal-prefecture-file:}") String file,
            @Value("${nexaluvia.checkout.holidays:}") String holidays,
            @Value("${nexaluvia.checkout.review-amount:100000}") int amount,
            @Value("${nexaluvia.checkout.review-count:3}") int count) {
        Set<LocalDate> dates = holidays.isBlank() ? Set.of() : Arrays.stream(holidays.split(",", -1))
                .map(String::strip).map(LocalDate::parse).collect(Collectors.toUnmodifiableSet());
        return new OrderPolicy(terms, postalPrefectures(file), dates, amount, count);
    }

    static Map<String, String> postalPrefectures(String file) {
        if (file.isBlank()) return Map.of();
        var values = new HashMap<String, String>();
        try (var lines = Files.lines(Path.of(file))) {
            lines.filter(line -> !line.isBlank()).forEach(line -> {
                String[] columns = line.split(",", -1);
                if (columns.length != 2 || values.putIfAbsent(columns[0].strip(), columns[1].strip()) != null) {
                    throw new IllegalArgumentException("Invalid or duplicate postal prefecture mapping");
                }
            });
        } catch (IOException failure) {
            throw new IllegalStateException("Unable to read postal prefecture file", failure);
        }
        return Map.copyOf(values);
    }

    @Bean
    @Profile("database")
    PointReservationService pointReservationService(MemberRepository members, PointEntryRepository pointEntries) {
        return new PointReservationService(members, pointEntries);
    }

    @Bean
    @Profile("database")
    MailQueueService mailQueueService(MailQueueRepository repository) {
        return new MailQueueService(repository);
    }

    @Bean
    @Profile("database")
    OrderDetailsRepository orderDetailsRepository(DataSource source) {
        return new OrderDetailsRepository(new JdbcTemplate(source));
    }

    @Bean
    @Profile("database")
    OrderConfirmationTransactions orderConfirmationTransactions(CustomerOrderRepository orders,
            OrderDetailsRepository details, CartRepository carts, CartReadService reader, MemberRepository members,
            InventoryRepository inventory, CouponRepository coupons, PointReservationService points,
            CheckoutPricing pricing, OrderPolicy policy, MailQueueService mail, JsonMapper mapper) {
        return new OrderConfirmationTransactions(orders, details, carts, reader, members, inventory, coupons,
                points, pricing, policy, mail, mapper);
    }
}
