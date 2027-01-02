package com.nexaluvia.core.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** Member-scoped, read-only order history. Historical names/prices are order snapshots. */
public class OrderDetailRepository {
    public record Order(long id, String orderNo, String statusCode, Instant orderedAt,
            String recipientName, String shipAddress, LocalDate deliveryDate,
            int itemTotal, int couponDiscount, int shippingFee, int pointUsed, int payTotal, int taxTotal) {}
    public record Item(long orderItemId, long productId, String productName, int unitPrice,
            int taxRate, int quantity, boolean returnable) {}
    public record Shipment(String carrierCode, String trackingNo, Instant shippedAt) {}
    public record Return(long returnId, String statusCode, Instant requestedAt, Integer refundAmount) {}
    public record ReturnItem(long returnId, long orderItemId, String productName, int quantity) {}

    private final JdbcTemplate jdbc;

    public OrderDetailRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Order> findMemberOrder(long memberId, String orderNo) {
        return jdbc.query("""
                SELECT order_id, order_no, status_code, ordered_at, recipient_name, ship_address, delivery_date,
                       item_total, coupon_discount, shipping_fee, point_used, pay_total, tax_total
                FROM ec.orders WHERE member_id = ? AND order_no = ? AND deleted_at IS NULL
                """, (rs, n) -> new Order(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getTimestamp(4).toInstant(), rs.getString(5), rs.getString(6),
                rs.getObject(7, LocalDate.class), rs.getInt(8), rs.getInt(9), rs.getInt(10),
                rs.getInt(11), rs.getInt(12), rs.getInt(13)), memberId, orderNo).stream().findFirst();
    }

    public List<Item> items(long orderId) {
        // A discontinued SKU still identifies the product bought in an historical order.
        return jdbc.query("""
                SELECT i.order_item_id, s.product_id, i.product_name, i.unit_price, i.tax_rate,
                       i.quantity, i.is_returnable
                FROM ec.order_items i JOIN ec.skus s ON s.sku_id = i.sku_id
                WHERE i.order_id = ? AND i.deleted_at IS NULL ORDER BY i.order_item_id
                """, (rs, n) -> new Item(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4),
                rs.getInt(5), rs.getInt(6), rs.getBoolean(7)), orderId);
    }

    public Optional<Shipment> latestShipment(long orderId) {
        return jdbc.query("""
                SELECT carrier_code, tracking_no, shipped_at FROM ec.shipments
                WHERE order_id = ? AND deleted_at IS NULL
                ORDER BY shipped_at DESC, shipment_id DESC LIMIT 1
                """, (rs, n) -> new Shipment(rs.getString(1), rs.getString(2),
                rs.getTimestamp(3).toInstant()), orderId).stream().findFirst();
    }

    public List<Return> returns(long orderId) {
        return jdbc.query("""
                SELECT return_id, status_code, requested_at, refund_amount FROM ec.returns
                WHERE order_id = ? AND deleted_at IS NULL ORDER BY return_id
                """, (rs, n) -> new Return(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
                rs.getObject(4, Integer.class)), orderId);
    }

    public List<ReturnItem> returnItems(long orderId) {
        // Restrict both parents to the owned order, even if a bad foreign-key combination was stored.
        return jdbc.query("""
                SELECT r.return_id, i.order_item_id, i.product_name, ri.quantity
                FROM ec.returns r JOIN ec.return_items ri ON ri.return_id = r.return_id
                JOIN ec.order_items i ON i.order_item_id = ri.order_item_id AND i.order_id = r.order_id
                WHERE r.order_id = ? AND r.deleted_at IS NULL AND ri.deleted_at IS NULL AND i.deleted_at IS NULL
                ORDER BY r.return_id, i.order_item_id
                """, (rs, n) -> new ReturnItem(rs.getLong(1), rs.getLong(2), rs.getString(3),
                rs.getInt(4)), orderId);
    }
}
