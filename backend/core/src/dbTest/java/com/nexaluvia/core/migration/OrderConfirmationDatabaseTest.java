package com.nexaluvia.core.migration;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.client.payment.PaymentGateway;
import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.entity.CustomerOrder;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.*;
import com.nexaluvia.core.service.MailQueueService;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.cart.CartReadService;
import com.nexaluvia.core.service.order.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Real PostgreSQL and JPA: verifies the order writes and compensation against migrated tables. */
class OrderConfirmationDatabaseTest {
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00Z");
    private static final String ACTOR = "guest";

    @Test
    void createsPendingOrderAndFinalizesWithMailAndCartDeletion() {
        run((jdbc, writer, reader, pricing, owner, sku) -> {
            var input = input(reader, pricing, owner, "success");
            var prepared = writer.prepare(owner, input, NOW);
            long id = prepared.state().orderId();
            assertTrue(prepared.created());
            assertEquals("10", prepared.state().statusCode());
            assertEquals(1, queryInt(jdbc, "SELECT allocated_qty FROM ec.inventories WHERE sku_id = ?", sku));
            assertEquals(1, queryInt(jdbc, "SELECT count(*) FROM ec.order_items WHERE order_id = ?", id));
            assertEquals("10", writer.lookup(owner, input.key(), input.contactEmail()).orElseThrow().paymentStatus());
            assertFalse(writer.prepare(owner, input, NOW).created());
            assertEquals("E2003", assertThrows(BusinessException.class,
                    () -> writer.prepare(owner, input(reader, pricing, owner, "different"), NOW)).code());
            var authorization = new PaymentGateway.Result(PaymentGateway.Status.AUTHORIZED, "test-" + owner.guestCartId(),
                    NOW.plusSeconds(3600), null);
            var complete = writer.complete(id, authorization, ACTOR, NOW);
            assertEquals("20", complete.statusCode());
            assertEquals("20", complete.paymentStatus());
            assertEquals(0, queryInt(jdbc, "SELECT count(*) FROM ec.carts WHERE cart_id = ?", owner.guestCartId()));
            assertEquals(1, queryInt(jdbc, "SELECT allocated_qty FROM ec.inventories WHERE sku_id = ?", sku));
            assertEquals(2, queryInt(jdbc, "SELECT count(*) FROM ec.order_status_logs WHERE order_id = ?", id));
            assertEquals(1, queryInt(jdbc, "SELECT count(*) FROM ec.mail_queue WHERE to_address = ?", input.contactEmail()));
            writer.complete(id, authorization, ACTOR, NOW);
            assertEquals(1, queryInt(jdbc, "SELECT count(*) FROM ec.mail_queue WHERE to_address = ?", input.contactEmail()));
        });
    }

    @Test
    void cancelsRejectedOrderRestoresStockAndKeepsCart() {
        run((jdbc, writer, reader, pricing, owner, sku) -> {
            var prepared = writer.prepare(owner, input(reader, pricing, owner, "decline"), NOW);
            long id = prepared.state().orderId();
            var canceled = writer.cancel(id, "与信失敗", ACTOR, NOW);
            assertEquals("90", canceled.statusCode());
            assertEquals("30", canceled.paymentStatus());
            assertEquals(0, queryInt(jdbc, "SELECT allocated_qty FROM ec.inventories WHERE sku_id = ?", sku));
            assertEquals(1, queryInt(jdbc, "SELECT version FROM ec.inventories WHERE sku_id = ?", sku));
            assertEquals(1, queryInt(jdbc, "SELECT count(*) FROM ec.carts WHERE cart_id = ?", owner.guestCartId()));
            writer.cancel(id, "与信失敗", ACTOR, NOW);
            assertEquals(0, queryInt(jdbc, "SELECT allocated_qty FROM ec.inventories WHERE sku_id = ?", sku));
            assertEquals(2, queryInt(jdbc, "SELECT count(*) FROM ec.order_status_logs WHERE order_id = ?", id));
            assertTrue(writer.prepare(owner, input(reader, pricing, owner, "new-key"), NOW).created());
        });
    }

    private static OrderConfirmationTransactions.Input input(CartReadService reader, CheckoutPricing pricing,
            CartOwner owner, String suffix) {
        String hash = pricing.quote(reader.confirmation(owner, NOW), "1000001", 0, 0).quoteHash();
        return new OrderConfirmationTransactions.Input(owner.guestCartId() + "-" + suffix, hash,
                new CustomerOrder.Shipping("Test guest", "1000001", "東京都千代田区", "0300000000", "10", null, "00"),
                owner.guestCartId() + "@example.invalid", "10", 0, "test-v1");
    }

    @FunctionalInterface
    private interface Scenario {
        void run(JdbcTemplate jdbc, OrderConfirmationTransactions writer, CartReadService reader,
                CheckoutPricing pricing, CartOwner owner, long sku);
    }

    private static void run(Scenario scenario) {
        MigrationMain.main(new String[0]);
        try (var context = new AnnotationConfigApplicationContext(MailQueueServiceTest.Config.class)) {
            var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            var carts = context.getBean(CartRepository.class);
            var inventory = context.getBean(InventoryRepository.class);
            var coupons = context.getBean(CouponRepository.class);
            var members = context.getBean(MemberRepository.class);
            var reader = new CartReadService(carts, context.getBean(CartCatalogRepository.class),
                    context.getBean(ProductImageRepository.class), context.getBean(PriceRepository.class), inventory, coupons);
            var pricing = new CheckoutPricing(new ShippingPolicy(550, 1100, 5000, List.of("90")), 10);
            var writer = new OrderConfirmationTransactions(context.getBean(CustomerOrderRepository.class),
                    new OrderDetailsRepository(jdbc), carts, reader, members, inventory, coupons,
                    new PointReservationService(members, context.getBean(PointEntryRepository.class)), pricing,
                    new OrderPolicy("test-v1", Map.of("1000001", "東京都"), Set.of(), 100000, 3),
                    context.getBean(MailQueueService.class), JsonMapper.builder().build());
            UUID id = UUID.randomUUID();
            tx.executeWithoutResult(status -> OperationAuditContext.asActor(ACTOR, NOW, () -> {
                String code = id.toString().substring(0, 12);
                long product = jdbc.queryForObject("""
                        INSERT INTO ec.products(product_code,name,publish_code,created_by,updated_by)
                        VALUES (?,'Fixture','20','guest','guest') RETURNING product_id
                        """, Long.class, code);
                long sku = jdbc.queryForObject("""
                        INSERT INTO ec.skus(sku_code,product_id,is_active,created_by,updated_by)
                        VALUES (?,?,true,'guest','guest') RETURNING sku_id
                        """, Long.class, code, product);
                jdbc.update("""
                        INSERT INTO ec.inventories(sku_id,stock_qty,allocated_qty,created_by,updated_by)
                        VALUES (?,5,0,'guest','guest')
                        """, sku);
                jdbc.update("""
                        INSERT INTO ec.prices(sku_id,price_code,amount,start_at,created_by,updated_by)
                        VALUES (?,'10',500,TIMESTAMPTZ '2026-01-01 00:00:00+00','guest','guest')
                        """, sku);
                jdbc.update("""
                        INSERT INTO ec.carts(cart_id,last_updated_at,created_by,updated_by)
                        VALUES (?,CURRENT_TIMESTAMP,'guest','guest')
                        """, id);
                jdbc.update("""
                        INSERT INTO ec.cart_items(cart_id,sku_id,quantity,price_when_added,created_by,updated_by)
                        VALUES (?,?,1,500,'guest','guest')
                        """, id, sku);
                scenario.run(jdbc, writer, reader, pricing, new CartOwner(null, id), sku);
                status.setRollbackOnly();
                return null;
            }));
        }
    }

    private static int queryInt(JdbcTemplate jdbc, String query, Object id) {
        return jdbc.queryForObject(query, Integer.class, id);
    }
}
