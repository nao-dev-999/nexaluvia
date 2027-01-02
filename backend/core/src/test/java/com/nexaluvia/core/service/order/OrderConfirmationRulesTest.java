package com.nexaluvia.core.service.order;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.service.cart.CheckoutCart;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OrderConfirmationRulesTest {
    @Test
    void orderNumberUsesJapanDateEightDigitSequenceAndMod97() {
        var now = Instant.parse("2027-01-01T15:00:00Z");
        String no = OrderNumber.create(now, 123);
        assertEquals("27010200000123", no.substring(0, 14));
        assertEquals(Long.parseLong(no.substring(0, 14)) % 97, Long.parseLong(no.substring(14)));
        assertEquals(16, no.length());
        assertThrows(IllegalStateException.class, () -> OrderNumber.create(now, 100_000_000L));
    }

    @Test
    void couponExcludesItemsAndResidualCannotExceedLineAmount() {
        var cart = new CheckoutCart(List.of(line(3, 100, true), line(2, 1, true),
                line(1, 1, false)), 102, 100);
        var allocated = OrderAllocation.allocate(cart, 100, 2);
        assertEquals(100, allocated.stream().mapToInt(OrderAllocation.Allocated::couponAllocated).sum());
        assertEquals(2, allocated.stream().mapToInt(OrderAllocation.Allocated::pointAllocated).sum());
        assertEquals(0, allocated.get(2).couponAllocated());
        for (var item : allocated) {
            assertTrue(item.couponAllocated() + item.pointAllocated() <= item.line().amount());
        }
    }

    @Test
    void allocationRemainderUsesLargestGrossThenSmallestCartItemId() {
        var cart = new CheckoutCart(List.of(line(3, 100, true), line(2, 100, true), line(1, 20, true)), 220, 1);
        var result = OrderAllocation.allocate(cart, 1, 0);
        assertEquals(List.of(0, 1, 0), result.stream().map(OrderAllocation.Allocated::couponAllocated).toList());
        // Full use of almost fully discounted items must spill the rounding remainder rather than over-allocate.
        var all = OrderAllocation.allocate(cart, 219, 1);
        assertEquals(220, all.stream().mapToInt(a -> a.couponAllocated() + a.pointAllocated()).sum());
        all.forEach(a -> assertEquals(a.line().amount(), a.couponAllocated() + a.pointAllocated()));
    }

    @Test
    void prefectureUnknownIsHeldAndNextBusinessDaySkipsWeekendAndHoliday() {
        var policy = new OrderPolicy("v1", Map.of("1000001", "東京都"),
                Set.of(LocalDate.parse("2027-01-04")), 100000, 3);
        assertFalse(policy.postalMismatch("1000001", "東京都千代田区"));
        assertTrue(policy.postalMismatch("1000001", "大阪府大阪市"));
        assertTrue(policy.postalMismatch("0000000", "東京都千代田区"));
        assertTrue(policy.highAmount(100000));
        assertFalse(policy.highAmount(99999));
        assertTrue(policy.frequent(3));
        assertFalse(policy.frequent(2));
        assertEquals(Instant.parse("2027-01-05T03:00:00Z"), policy.nextBusinessNoon(Instant.parse("2027-01-01T10:00:00Z")));
    }

    private static CheckoutCart.Line line(long id, int amount, boolean eligible) {
        return new CheckoutCart.Line(id, 1, amount, "SKU" + id, "Test product", amount,
                id, true, eligible, null, null);
    }
}
