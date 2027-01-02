package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.CustomerOrder;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Explicit SQL for multi-table order writes, sharing the JpaTransactionManager writer connection. */
public class OrderDetailsRepository {
    public record Payment(String statusCode, String transactionId) {}
    public record Item(long skuId, int quantity) {}
    private final JdbcTemplate jdbc;

    public OrderDetailsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record ItemSnapshot(long skuId, String productName, int unitPrice, int taxRate, int quantity,
            int couponAllocated, int pointAllocated, boolean returnable) {}

    public void insertItem(long orderId, ItemSnapshot item, String actor, Instant now) {
        jdbc.update("""
                INSERT INTO ec.order_items(order_id, sku_id, product_name, unit_price, tax_rate, quantity,
                  coupon_allocated, point_allocated, is_returnable, created_at, created_by, updated_at, updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, orderId, item.skuId(), item.productName(), item.unitPrice(), item.taxRate(), item.quantity(),
                item.couponAllocated(), item.pointAllocated(), item.returnable(), ts(now), actor, ts(now), actor);
    }

    public List<Item> items(long orderId) {
        return jdbc.query("""
                SELECT sku_id, quantity FROM ec.order_items WHERE order_id = ? AND deleted_at IS NULL ORDER BY sku_id
                """, (rs, n) -> new Item(rs.getLong(1), rs.getInt(2)), orderId);
    }

    public record MailItem(String productName, String color, String size, int quantity, int amount) {}

    public List<MailItem> mailItems(long orderId) {
        return jdbc.query("""
                SELECT i.product_name, s.color, s.size, i.quantity, i.unit_price FROM ec.order_items i
                JOIN ec.skus s ON s.sku_id = i.sku_id WHERE i.order_id = ? AND i.deleted_at IS NULL
                ORDER BY i.order_item_id
                """, (rs, n) -> new MailItem(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getInt(4), rs.getInt(5)), orderId);
    }

    public void insertPayment(long id, String methodCode, int total, String actor, Instant now) {
        jdbc.update("""
                INSERT INTO ec.payments(order_id, method_code, amount, status_code,
                  created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,?,?,?,?)
                """, id, methodCode, total, total == 0 ? "40" : "10", ts(now), actor, ts(now), actor);
    }

    public Payment payment(long id) {
        return jdbc.queryForObject("""
                SELECT status_code, transaction_id FROM ec.payments WHERE order_id = ? AND deleted_at IS NULL
                """, (rs, n) -> new Payment(rs.getString(1), rs.getString(2)), id);
    }

    public void updatePayment(long id, String status, String transactionId, Instant now, Instant expiry, String actor) {
        requireOne(jdbc.update("""
                UPDATE ec.payments SET status_code = ?, transaction_id = coalesce(?,transaction_id),
                    authorized_at = ?, auth_expires_at = ?, version = version + 1, updated_at = ?, updated_by = ?
                WHERE order_id = ? AND deleted_at IS NULL
                """, status, transactionId, expiry == null ? null : ts(now), expiry == null ? null : ts(expiry),
                ts(now), actor, id));
    }

    public void insertCouponUse(long id, long couponId, long memberId, int discount, String actor, Instant now) {
        jdbc.update("""
                INSERT INTO ec.coupon_uses(order_id,coupon_id,member_id,discount_amount,
                    created_at,created_by,updated_at,updated_by) VALUES (?,?,?,?,?,?,?,?)
                """, id, couponId, memberId, discount, ts(now), actor, ts(now), actor);
    }

    /** Called with the order locked. Expired coupons are deliberately not restored. */
    public void restoreCoupon(long id, String actor, Instant now) {
        var coupons = jdbc.query("""
                SELECT u.coupon_id FROM ec.coupon_uses u JOIN ec.coupons c ON c.coupon_id = u.coupon_id
                WHERE u.order_id = ? AND u.canceled_at IS NULL AND u.deleted_at IS NULL
                  AND c.deleted_at IS NULL AND c.end_at > ? FOR UPDATE OF c
                """, (rs, n) -> rs.getLong(1), id, ts(now));
        for (long couponId : coupons) {
            requireOne(jdbc.update("""
                    UPDATE ec.coupons SET used_count = used_count - 1, updated_at = ?, updated_by = ?
                    WHERE coupon_id = ? AND used_count > 0
                    """, ts(now), actor, couponId));
            requireOne(jdbc.update("""
                    UPDATE ec.coupon_uses SET canceled_at = ?, updated_at = ?, updated_by = ?, version = version + 1
                    WHERE order_id = ? AND coupon_id = ? AND canceled_at IS NULL AND deleted_at IS NULL
                    """, ts(now), ts(now), actor, id, couponId));
        }
    }

    public void statusLog(long id, String from, String to, String reason, String actor, Instant now) {
        jdbc.update("""
                INSERT INTO ec.order_status_logs(order_id,from_code,to_code,reason,changed_by,
                   created_at,created_by,updated_at,updated_by) VALUES (?,?,?,?,?,?,?,?,?)
                """, id, from, to, reason, actor, ts(now), actor, ts(now), actor);
    }

    public long countRecent(CustomerOrder order, Instant from, Instant now) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM ec.orders WHERE deleted_at IS NULL AND status_code <> '90'
                    AND ordered_at >= ? AND ordered_at <= ?
                    AND (member_id = ? OR contact_email = ?)
                """, Long.class, ts(from), ts(now), order.getMemberId(), order.getContactEmail());
    }

    public void holdRecent(CustomerOrder order, Instant from, Instant now, Instant deadline) {
        var ids = jdbc.query("""
                SELECT order_id FROM ec.orders WHERE deleted_at IS NULL AND status_code = '20'
                    AND ordered_at >= ? AND ordered_at <= ? AND order_id <> ?
                    AND (member_id = ? OR contact_email = ?)
                ORDER BY order_id FOR UPDATE SKIP LOCKED
                """, (rs, n) -> rs.getLong(1), ts(from), ts(now), order.getOrderId(),
                order.getMemberId(), order.getContactEmail());
        for (long id : ids) {
            requireOne(jdbc.update("""
                    UPDATE ec.orders SET status_code = '15', confirm_due_at = ?, version = version + 1,
                        updated_at = ?, updated_by = 'AP0015' WHERE order_id = ?
                    """, ts(deadline), ts(now), id));
            statusLog(id, "20", "15", "1時間に3件以上の注文", "AP0015", now);
        }
    }

    public void deleteCart(UUID id) {
        // Includes logically deleted lines because their foreign key also references the parent.
        jdbc.update("DELETE FROM ec.cart_items WHERE cart_id = ?", id);
        jdbc.update("DELETE FROM ec.carts WHERE cart_id = ?", id);
    }

    private static Timestamp ts(Instant time) { return Timestamp.from(time); }

    private static void requireOne(int rows) {
        if (rows != 1) throw new IllegalStateException("Unexpected order update count");
    }
}
