package com.nexaluvia.api.service.order;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.client.delivery.DeliveryGateway;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.exception.ExternalApiException;
import com.nexaluvia.core.service.order.OrderDetailQueryService;
import com.nexaluvia.core.service.order.OrderDetailQueryService.Detail;
import com.nexaluvia.core.service.order.OrderDetailQueryService.ShipmentView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OrderDetailApplicationServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00Z");
    private final AtomicInteger calls = new AtomicInteger();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final DeliveryGateway failing = (carrier, tracking) -> {
        calls.incrementAndGet();
        assertEquals("10", carrier);
        assertEquals("TRACK", tracking);
        throw new ExternalApiException("IF0002", "status", ExternalApiException.Result.NO_RESPONSE, null);
    };

    @Test
    void trackingErrorDoesNotFailOrderDetail() {
        var service = service(new ShipmentView("10", "TRACK", NOW), failing);
        assertNull(service.detail(42, "ORDER").deliveryStatus());
        assertEquals(1, calls.get());
    }

    @Test
    void trackingIsNotCalledWhenMissingOrOrderNotOwned() {
        assertNull(service(null, failing).detail(42, "ORDER").deliveryStatus());
        assertNull(service(new ShipmentView("10", "", NOW), failing).detail(42, "ORDER").deliveryStatus());
        var query = new OrderDetailQueryService(null) {
            @Override public Detail detail(long memberId, String orderNo, Instant now) {
                throw new BusinessException("E0004");
            }
        };
        assertEquals("E0004", assertThrows(BusinessException.class,
                () -> new OrderDetailApplicationService(query, failing, clock).detail(42, "ORDER")).code());
        assertEquals(0, calls.get());
    }

    @Test
    void successfulTrackingResultIsReturned() {
        assertEquals("配送中", service(new ShipmentView("10", "TRACK", NOW), (c, t) -> "配送中")
                .detail(42, "ORDER").deliveryStatus());
    }

    private OrderDetailApplicationService service(ShipmentView shipment, DeliveryGateway gateway) {
        var query = new OrderDetailQueryService(null) {
            @Override public Detail detail(long memberId, String orderNo, Instant now) {
                assertEquals(42, memberId);
                assertEquals("ORDER", orderNo);
                assertEquals(NOW, now);
                return new Detail(null, List.of(), shipment, false, false, List.of());
            }
        };
        return new OrderDetailApplicationService(query, gateway, clock);
    }
}
