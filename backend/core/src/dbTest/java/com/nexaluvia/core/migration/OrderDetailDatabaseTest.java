package com.nexaluvia.core.migration;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.OrderDetailRepository;
import com.nexaluvia.core.service.order.OrderDetailQueryService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OrderDetailDatabaseTest {
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00Z");

    @Test
    void membersSeeOnlyTheirOwnOrderAndLatestActiveShipmentAndReturnHistory() {
        MigrationMain.main(new String[0]);
        try (var context = new AnnotationConfigApplicationContext(MailQueueServiceTest.Config.class)) {
            var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            tx.executeWithoutResult(status -> {
                String key = UUID.randomUUID().toString();
                long member = member(jdbc, key + "a");
                long other = member(jdbc, key + "b");
                long product = jdbc.queryForObject("""
                        INSERT INTO ec.products(product_code,name,publish_code,created_by,updated_by)
                        VALUES (?,'Current name','20','test','test') RETURNING product_id
                        """, Long.class, key.substring(0, 12));
                long sku = jdbc.queryForObject("""
                        INSERT INTO ec.skus(sku_code,product_id,is_active,created_by,updated_by)
                        VALUES (?,?,false,'test','test') RETURNING sku_id
                        """, Long.class, key.substring(0, 12), product);
                jdbc.update("UPDATE ec.skus SET deleted_at = ? WHERE sku_id = ?", Timestamp.from(NOW), sku);
                String no = key.substring(0, 16);
                String guestNo = key.substring(16, 32);
                long order = order(jdbc, no, member, key + "a");
                long guestOrder = order(jdbc, guestNo, null, key + "b");
                long item = item(jdbc, order, sku, "Purchased name");
                long unrelatedItem = item(jdbc, guestOrder, sku, "Unrelated private item");

                shipment(jdbc, order, "OLD", NOW.minusSeconds(2), false);
                shipment(jdbc, order, "LATEST", NOW.minusSeconds(1), false);
                shipment(jdbc, order, "DELETED", NOW, true);
                long activeReturn = returned(jdbc, order, "10", false);
                long withdrawn = returned(jdbc, order, "50", false);
                long deleted = returned(jdbc, order, "40", true);
                returnItem(jdbc, activeReturn, item, 2, false);
                returnItem(jdbc, withdrawn, item, 1, false);
                returnItem(jdbc, deleted, item, 2, false);
                returnItem(jdbc, activeReturn, item, 2, true);
                returnItem(jdbc, activeReturn, unrelatedItem, 4, false);

                var service = new OrderDetailQueryService(new OrderDetailRepository(jdbc));
                var detail = service.detail(member, no, NOW);
                assertEquals(product, detail.items().getFirst().item().productId());
                assertEquals("Purchased name", detail.items().getFirst().item().productName());
                assertEquals(3, detail.items().getFirst().returnableQuantity());
                assertEquals("LATEST", detail.shipment().trackingNo());
                assertEquals(2, detail.returns().size());
                assertEquals(activeReturn, detail.returns().getFirst().returnId());
                assertEquals(1, detail.returns().getFirst().items().size());
                assertTrue(detail.canReturn());
                assertFalse(detail.canCancel());
                assertEquals("E0004", assertThrows(BusinessException.class, () -> service.detail(other, no, NOW)).code());
                assertEquals("E0004", assertThrows(BusinessException.class, () -> service.detail(member, guestNo, NOW)).code());
                jdbc.update("UPDATE ec.orders SET deleted_at = ? WHERE order_id = ?", Timestamp.from(NOW), order);
                assertEquals("E0004", assertThrows(BusinessException.class, () -> service.detail(member, no, NOW)).code());
                status.setRollbackOnly();
            });
        }
    }

    private static long member(JdbcTemplate jdbc, String key) {
        return jdbc.queryForObject("""
                INSERT INTO ec.members(email,full_name,status_code,created_by,updated_by)
                VALUES (?,'Test member','20','test','test') RETURNING member_id
                """, Long.class, key + "@example.invalid");
    }

    private static long order(JdbcTemplate jdbc, String no, Long member, String key) {
        return jdbc.queryForObject("""
                INSERT INTO ec.orders(order_no,member_id,contact_email,status_code,recipient_name,postal_code,
                    ship_address,ship_phone,shipping_method_code,item_total,coupon_discount,shipping_fee,
                    point_used,pay_total,tax_total,idempotency_key,ordered_at,created_by,updated_by)
                VALUES (?,?,'test@example.invalid','40','Test recipient','1000001','Test address',
                    '0300000000','10',500,0,0,0,500,45,?,?,'test','test') RETURNING order_id
                """, Long.class, no, member, key, Timestamp.from(NOW.minusSeconds(100)));
    }

    private static long item(JdbcTemplate jdbc, long order, long sku, String name) {
        return jdbc.queryForObject("""
                INSERT INTO ec.order_items(order_id,sku_id,product_name,unit_price,tax_rate,quantity,
                    is_returnable,created_by,updated_by)
                VALUES (?,?,?,100,10,5,true,'test','test') RETURNING order_item_id
                """, Long.class, order, sku, name);
    }

    private static void shipment(JdbcTemplate jdbc, long order, String tracking, Instant shipped, boolean deleted) {
        jdbc.update("""
                INSERT INTO ec.shipments(order_id,carrier_code,tracking_no,shipped_at,deleted_at,created_by,updated_by)
                VALUES (?,'10',?,?,?,'test','test')
                """, order, tracking, Timestamp.from(shipped), deleted ? Timestamp.from(NOW) : null);
    }

    private static long returned(JdbcTemplate jdbc, long order, String code, boolean deleted) {
        return jdbc.queryForObject("""
                INSERT INTO ec.returns(order_id,status_code,reason_code,requested_at,deleted_at,created_by,updated_by)
                VALUES (?,?,'10',?,?,'test','test') RETURNING return_id
                """, Long.class, order, code, Timestamp.from(NOW), deleted ? Timestamp.from(NOW) : null);
    }

    private static void returnItem(JdbcTemplate jdbc, long returnId, long item, int quantity, boolean deleted) {
        jdbc.update("""
                INSERT INTO ec.return_items(return_id,order_item_id,quantity,deleted_at,created_by,updated_by)
                VALUES (?,?,?,?,'test','test')
                """, returnId, item, quantity, deleted ? Timestamp.from(NOW) : null);
    }
}
