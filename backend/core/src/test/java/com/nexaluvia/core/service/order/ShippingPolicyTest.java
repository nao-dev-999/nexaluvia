package com.nexaluvia.core.service.order;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShippingPolicyTest {
    private final ShippingPolicy shipping = new ShippingPolicy(550, 1100, 5000,
            List.of("900", "0123", "0456789"));

    @Test void exactPostalCodesAndPrefixesIncludingLeadingZeros() {
        assertEquals(1100, shipping.fee("9000001", 100000));
        assertEquals(1100, shipping.fee("0123456", 100000));
        assertEquals(1100, shipping.fee("0456789", 100000));
        assertEquals(550, shipping.fee("0456780", 4999));
        assertEquals(0, shipping.fee("9999999", 5000));
        assertThrows(IllegalArgumentException.class, () -> new ShippingPolicy(550, 1100, 5000, List.of("90-00")));
    }

    @Test void deliveryDatesUseJapanTodayAndRemoteOnlyAllowsNoPreference() {
        var beforeMidnight = shipping.options("1000001", 0, Instant.parse("2027-01-31T14:59:59Z"));
        assertEquals(8, beforeMidnight.deliveryDates().size());
        assertEquals(LocalDate.of(2027, 2, 3), beforeMidnight.deliveryDates().getFirst());
        assertEquals(LocalDate.of(2027, 2, 10), beforeMidnight.deliveryDates().getLast());
        var afterMidnight = shipping.options("1000001", 0, Instant.parse("2027-01-31T15:00:00Z"));
        assertEquals(LocalDate.of(2027, 2, 4), afterMidnight.deliveryDates().getFirst());
        assertEquals(List.of("00", "10", "20", "30", "40", "50"), afterMidnight.deliverySlots());
        assertEquals(List.of(new ShippingPolicy.Option("10", "宅配便", 550)), afterMidnight.items());
        var remote = shipping.options("0123456", 50000, Instant.parse("2027-01-31T15:00:00Z"));
        assertTrue(remote.deliveryDates().isEmpty());
        assertEquals(List.of("00"), remote.deliverySlots());
        assertEquals(1100, remote.items().getFirst().shippingFee());
    }
}
