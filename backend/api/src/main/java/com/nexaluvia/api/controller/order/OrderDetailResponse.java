package com.nexaluvia.api.controller.order;

import com.nexaluvia.api.service.order.OrderDetailApplicationService.Result;
import com.nexaluvia.core.service.order.OrderPolicy;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

public record OrderDetailResponse(String orderNo, String statusCode, String orderedAt,
        String recipientName, String shipAddress, String deliveryDate, List<Item> items,
        int itemTotal, int couponDiscount, int shippingFee, int pointUsed, int payTotal, int taxTotal,
        String trackingNo, String shippedAt, String deliveryStatus, boolean canCancel, boolean canReturn,
        List<Return> returns) {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX")
            .withZone(OrderPolicy.JAPAN);

    public record Item(long orderItemId, long productId, String productName, int unitPrice, int taxRate,
            int quantity, int returnableQuantity) {}
    public record Return(long returnId, String statusCode, String requestedAt, Integer refundAmount,
            List<ReturnItem> items) {}
    public record ReturnItem(long orderItemId, String productName, int quantity) {}

    public static OrderDetailResponse from(Result result) {
        var detail = result.detail();
        var order = detail.order();
        var shipment = detail.shipment();
        var items = detail.items().stream().map(i -> new Item(i.item().orderItemId(), i.item().productId(),
                i.item().productName(), i.item().unitPrice(), i.item().taxRate(), i.item().quantity(),
                i.returnableQuantity())).toList();
        var returns = detail.returns().stream().map(r -> new Return(r.returnId(), r.statusCode(),
                time(r.requestedAt()), r.refundAmount(), r.items().stream()
                        .map(i -> new ReturnItem(i.orderItemId(), i.productName(), i.quantity())).toList())).toList();
        return new OrderDetailResponse(order.orderNo(), order.statusCode(), time(order.orderedAt()),
                order.recipientName(), order.shipAddress(), order.deliveryDate() == null ? null : order.deliveryDate().toString(), items, order.itemTotal(),
                order.couponDiscount(), order.shippingFee(), order.pointUsed(), order.payTotal(), order.taxTotal(),
                shipment == null ? null : shipment.trackingNo(), shipment == null ? null : time(shipment.shippedAt()),
                result.deliveryStatus(), detail.canCancel(), detail.canReturn(), returns);
    }

    private static String time(Instant value) {
        return value == null ? null : TIME.format(value);
    }
}
