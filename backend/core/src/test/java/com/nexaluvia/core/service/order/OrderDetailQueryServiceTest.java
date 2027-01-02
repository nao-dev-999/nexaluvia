package com.nexaluvia.core.service.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.OrderDetailRepository;
import com.nexaluvia.core.repository.OrderDetailRepository.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OrderDetailQueryServiceTest {
    private static final String NO = "2701020000000101";
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00Z");
    private final OrderDetailRepository repository = mock(OrderDetailRepository.class);
    private final OrderDetailQueryService service = new OrderDetailQueryService(repository);

    @Test
    void onlyOwnedOrdersProceedToDetailsAndInvalidIdsAreNotFound() {
        when(repository.findMemberOrder(12, NO)).thenReturn(Optional.empty());
        assertEquals("E0004", assertThrows(BusinessException.class, () -> service.detail(12, NO, NOW)).code());
        assertEquals("E0004", assertThrows(BusinessException.class,
                () -> service.detail(12, "12345678901234567", NOW)).code());
        verify(repository).findMemberOrder(12, NO);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void countsPendingApprovedRejectedRefundedButNotWithdrawnAndHidesRefundAmount() {
        when(repository.findMemberOrder(12, NO)).thenReturn(Optional.of(
                new Order(1, NO, "40", NOW, "Recipient", "Address", null, 1000, 0, 0, 0, 1000, 90)));
        when(repository.latestShipment(1)).thenReturn(Optional.of(new Shipment("10", "TRACK", NOW)));
        when(repository.items(1)).thenReturn(List.of(
                new Item(2, 3, "Snapshot", 100, 10, 10, true),
                new Item(4, 5, "Not returnable", 100, 10, 1, false)));
        when(repository.returns(1)).thenReturn(List.of(new Return(1, "10", NOW, 100),
                new Return(2, "20", NOW, 100), new Return(3, "30", NOW, 100),
                new Return(4, "40", NOW, 100), new Return(5, "50", NOW, 100)));
        when(repository.returnItems(1)).thenReturn(List.of(
                new ReturnItem(1, 2, "Snapshot", 1), new ReturnItem(2, 2, "Snapshot", 1),
                new ReturnItem(3, 2, "Snapshot", 1), new ReturnItem(4, 2, "Snapshot", 1),
                new ReturnItem(5, 2, "Snapshot", 2)));

        var result = service.detail(12, NO, NOW);
        assertEquals(NO, result.order().orderNo());
        assertEquals("Recipient", result.order().recipientName());
        assertEquals("TRACK", result.shipment().trackingNo());
        assertEquals(3, result.items().get(0).productId());
        assertEquals("Snapshot", result.items().get(0).productName());
        assertEquals(6, result.items().get(0).returnableQuantity());
        assertEquals(0, result.items().get(1).returnableQuantity());
        assertTrue(result.canReturn());
        assertFalse(result.canCancel());
        assertEquals(5, result.returns().size());
        assertEquals(2, result.returns().get(0).items().getFirst().orderItemId());
        assertEquals("Snapshot", result.returns().get(0).items().getFirst().productName());
        assertNull(result.returns().get(0).refundAmount());
        assertNull(result.returns().get(1).refundAmount());
        assertNull(result.returns().get(2).refundAmount());
        assertEquals(100, result.returns().get(3).refundAmount());
        assertNull(result.returns().get(4).refundAmount());
        assertFalse(service.detail(12, NO, NOW.plusSeconds(14 * 86400L + 1)).canReturn());
    }

    @Test
    void unshippedOrderCanBeCanceledAndHasEmptyHistory() {
        when(repository.findMemberOrder(12, NO)).thenReturn(Optional.of(
                new Order(1, NO, "20", NOW, "Recipient", "Address", null, 100, 0, 0, 0, 100, 9)));
        when(repository.latestShipment(1)).thenReturn(Optional.empty());
        when(repository.items(1)).thenReturn(List.of(new Item(2, 3, "Item", 100, 10, 1, true)));
        var result = service.detail(12, NO, NOW);
        assertTrue(result.canCancel());
        assertFalse(result.canReturn());
        assertNull(result.shipment());
        assertTrue(result.returns().isEmpty());
    }
}
