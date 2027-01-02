package com.nexaluvia.core.service.order;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

class OrderReturnPolicyTest {
    private static final Instant SHIPPED = Instant.parse("2027-01-02T14:59:59Z");
    private static final Instant DEADLINE = SHIPPED.plus(14, ChronoUnit.DAYS);

    @Test
    void cancellationOnlyBeforeShipmentInstruction() {
        for (String status : new String[]{"10", "15", "20", "30", "40", "60", "90"}) {
            assertEquals(status.equals("15") || status.equals("20"), OrderReturnPolicy.canCancel(status));
        }
    }

    @Test
    void returnDeadlineIncludesExactFourteenDaysNotOneNanosecondLater() {
        assertTrue(OrderReturnPolicy.withinReturnPeriod("40", SHIPPED, DEADLINE));
        assertFalse(OrderReturnPolicy.withinReturnPeriod("40", SHIPPED, DEADLINE.plusNanos(1)));
        assertFalse(OrderReturnPolicy.withinReturnPeriod("40", SHIPPED, SHIPPED.minusNanos(1)));
        assertFalse(OrderReturnPolicy.withinReturnPeriod("40", null, DEADLINE));
        for (String status : new String[]{"10", "15", "20", "30", "60", "90"}) {
            assertFalse(OrderReturnPolicy.withinReturnPeriod(status, SHIPPED, DEADLINE));
        }
    }

    @Test
    void quantityUsesOnlyPurchaseSnapshotAndNonWithdrawnReturns() {
        assertEquals(3, OrderReturnPolicy.returnableQuantity(true, true, 5, 2));
        assertEquals(0, OrderReturnPolicy.returnableQuantity(true, true, 5, Long.MAX_VALUE));
        assertEquals(0, OrderReturnPolicy.returnableQuantity(true, false, 5, 0));
        assertEquals(0, OrderReturnPolicy.returnableQuantity(false, true, 5, 0));
        for (String status : new String[]{"10", "20", "30", "40", "50"}) {
            assertEquals(!"50".equals(status), OrderReturnPolicy.consumesReturnQuantity(status));
        }
    }
}
