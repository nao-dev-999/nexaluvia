package com.nexaluvia.core.service.cart;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CouponPolicyTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static final List<CouponPolicy.Line> LINES =
            List.of(new CouponPolicy.Line(1, 3333), new CouponPolicy.Line(2, 7777));

    @Test void percentFloorsAndMinimumIncludesExcludedItems() {
        var policy = conditions("20", 12, 10_000, null, 0, false, Set.of(2L));
        var result = CouponPolicy.evaluate(policy, NOW, 11110, LINES);
        assertEquals(399, result.amount());
        assertNull(result.errorCode());
    }

    @Test void fixedAmountCapsAtEligibleTotal() {
        var result = CouponPolicy.evaluate(conditions("10", 5000, 0, null, 0, false, Set.of(2L)), NOW, 11110, LINES);
        assertEquals(3333, result.amount());
    }

    @Test void rejectsInvalidCouponReasonsWithoutDroppingCode() {
        assertEquals("E3002", CouponPolicy.evaluate(conditions("10", 100, 12000, null, 0, false, Set.of()),
                NOW, 11110, LINES).errorCode());
        assertEquals("E3003", CouponPolicy.evaluate(conditions("10", 100, 0, 1, 1, false, Set.of()),
                NOW, 11110, LINES).errorCode());
        assertEquals("E3001", CouponPolicy.evaluate(conditions("10", 100, 0, null, 0, true, Set.of()),
                NOW, 11110, LINES).errorCode());
        assertEquals("E3001", CouponPolicy.evaluate(conditions("10", 100, 0, null, 0, false, Set.of(1L, 2L)),
                NOW, 11110, LINES).errorCode());
        var expired = CouponPolicy.evaluate(conditions("10", 100, 0, null, 0, false, Set.of()),
                NOW.plusSeconds(100), 11110, LINES);
        assertEquals("E3001", expired.errorCode());
        assertEquals("TEST", expired.code());
        assertEquals(0, expired.amount());
    }

    @Test void zeroPricedEligibleItemCountsAndLongAmountDoesNotOverflowInt() {
        var result = CouponPolicy.evaluate(conditions("20", 10, 0, null, 0, false, Set.of()),
                NOW, 3_000_000_000L, List.of(new CouponPolicy.Line(1, 3_000_000_000L)));
        assertEquals(300_000_000L, result.amount());
        assertNull(CouponPolicy.evaluate(conditions("10", 100, 0, null, 0, false, Set.of()),
                NOW, 0, List.of(new CouponPolicy.Line(1, 0))).errorCode());
    }

    private static CouponPolicy.Conditions conditions(String code, int value, int minimum, Integer limit,
            int used, boolean alreadyUsed, Set<Long> exclusions) {
        return new CouponPolicy.Conditions("TEST", true, NOW.minusSeconds(100), NOW.plusSeconds(100),
                minimum, limit, used, alreadyUsed, code, value, exclusions);
    }
}
