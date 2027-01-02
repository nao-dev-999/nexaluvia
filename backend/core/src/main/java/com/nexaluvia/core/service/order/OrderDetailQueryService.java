package com.nexaluvia.core.service.order;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.OrderDetailRepository;
import com.nexaluvia.core.repository.OrderDetailRepository.Item;
import com.nexaluvia.core.repository.OrderDetailRepository.Order;
import com.nexaluvia.core.repository.OrderDetailRepository.ReturnItem;
import com.nexaluvia.core.repository.OrderDetailRepository.Shipment;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Load a consistent DB snapshot, leaving the external delivery lookup outside this transaction. */
public class OrderDetailQueryService {
    public record Detail(Order order, List<DetailItem> items, Shipment shipment, boolean canCancel,
            boolean canReturn, List<ReturnDetail> returns) {}
    public record DetailItem(Item item, int returnableQuantity) {}
    public record ReturnDetail(long returnId, String statusCode, Instant requestedAt, Integer refundAmount,
            List<ReturnItem> items) {}

    private final OrderDetailRepository repository;

    public OrderDetailQueryService(OrderDetailRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(long memberId, String orderNo, Instant now) {
        if (orderNo == null || orderNo.isBlank() || orderNo.length() > 16) throw new BusinessException("E0004");
        var order = repository.findMemberOrder(memberId, orderNo).orElseThrow(() -> new BusinessException("E0004"));
        var shipment = repository.latestShipment(order.id()).orElse(null);
        var returns = repository.returns(order.id());
        Map<Long, List<ReturnItem>> returnItems = repository.returnItems(order.id()).stream()
                .collect(Collectors.groupingBy(ReturnItem::returnId));
        Map<Long, Long> requested = new HashMap<>();
        var history = returns.stream().map(r -> {
            var items = List.copyOf(returnItems.getOrDefault(r.returnId(), List.of()));
            if (items.isEmpty()) throw new IllegalStateException("Return history has no active order items");
            if (OrderReturnPolicy.consumesReturnQuantity(r.statusCode())) {
                items.forEach(i -> requested.merge(i.orderItemId(), (long) Math.max(0, i.quantity()), Long::sum));
            }
            return new ReturnDetail(r.returnId(), r.statusCode(), r.requestedAt(),
                    "40".equals(r.statusCode()) ? r.refundAmount() : null, items);
        }).toList();
        boolean withinPeriod = OrderReturnPolicy.withinReturnPeriod(order.statusCode(),
                shipment == null ? null : shipment.shippedAt(), now);
        var items = repository.items(order.id()).stream()
                .map(i -> new DetailItem(i, OrderReturnPolicy.returnableQuantity(withinPeriod, i.returnable(),
                        i.quantity(), requested.getOrDefault(i.orderItemId(), 0L)))).toList();
        return new Detail(order, items, shipment, OrderReturnPolicy.canCancel(order.statusCode()),
                items.stream().anyMatch(i -> i.returnableQuantity() > 0), history);
    }
}
