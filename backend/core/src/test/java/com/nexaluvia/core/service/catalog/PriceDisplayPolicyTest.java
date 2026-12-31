package com.nexaluvia.core.service.catalog;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceDisplayPolicyTest {
    private static final Instant SALE = Instant.parse("2026-12-01T00:00:00Z");

    private static Instant before(int days) {
        return SALE.minus(days, ChronoUnit.DAYS);
    }

    private static PriceDisplayPolicy.Period regular(int days) {
        return new PriceDisplayPolicy.Period("10", 3900, before(days), null);
    }

    private static PriceDisplayPolicy.Period sale() {
        return new PriceDisplayPolicy.Period("20", 3300, SALE, SALE.plus(7, ChronoUnit.DAYS));
    }

    @Test
    void eligibleRegularPriceAndSaleEndExclusive() {
        var history = List.of(regular(40), sale());
        assertEquals(new PriceDisplayPolicy.Effective(3300, 3900),
                PriceDisplayPolicy.effective(history, before(70), SALE));
        assertEquals(new PriceDisplayPolicy.Effective(3900, null),
                PriceDisplayPolicy.effective(history, before(70), SALE.plus(7, ChronoUnit.DAYS)));
    }

    @Test
    void halfPeriodExactlyIsNotEnough() {
        assertFalse(PriceDisplayPolicy.eligible(List.of(regular(28)), before(70), SALE, 3900));
        assertTrue(PriceDisplayPolicy.eligible(List.of(regular(29)), before(70), SALE, 3900));
    }

    @Test
    void twoWeeksMinimumAndRecentSaleBoundary() {
        assertFalse(PriceDisplayPolicy.eligible(List.of(regular(13)), before(20), SALE, 3900));
        assertTrue(PriceDisplayPolicy.eligible(List.of(regular(14)), before(20), SALE, 3900));
        var oldRegular = new PriceDisplayPolicy.Period("10", 3900, before(56), before(14));
        assertFalse(PriceDisplayPolicy.eligible(List.of(oldRegular), before(60), SALE, 3900));
    }

    @Test
    void excludesPreviousSalesAndBeforePublication() {
        var oldSale = new PriceDisplayPolicy.Period("20", 3000, before(35), before(7));
        assertFalse(PriceDisplayPolicy.eligible(List.of(regular(56), oldSale), before(56), SALE, 3900));
        assertFalse(PriceDisplayPolicy.eligible(List.of(regular(56)), before(13), SALE, 3900));
        assertNull(PriceDisplayPolicy.effective(List.of(), before(56), SALE));
    }
}
