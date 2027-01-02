package com.nexaluvia.core.migration;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.entity.Cart;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.*;
import com.nexaluvia.core.service.cart.*;
import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.OrderPreviewService;
import com.nexaluvia.core.service.order.ShippingPolicy;
import java.util.List;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

class CartDatabaseTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private CartMutationService writer;
    private CartReadService reader;

    @BeforeAll static void start() {
        MigrationMain.main(new String[0]);
        context = new AnnotationConfigApplicationContext(Config.class);
    }

    @AfterAll static void stop() {
        if (context != null) context.close();
    }

    @BeforeEach void setUp() {
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        writer = context.getBean(CartMutationService.class);
        reader = context.getBean(CartReadService.class);
    }

    @Test void guestCartUsesNewIdAndFreshPricesStockAndSoftDelete() {
        var sku = sku(5, 0);
        var unknown = new CartOwner(null, UUID.randomUUID());
        var result = mutate(unknown, () -> writer.add(unknown, sku.code(), 2, NOW));
        assertTrue(result.newGuestCart());
        assertNotEquals(unknown.guestCartId(), result.cartId());
        var owner = new CartOwner(null, result.cartId());
        var first = read(owner);
        assertEquals("E1001", first.items().getFirst().unavailableCode());
        assertEquals(0, first.itemTotal());
        assertEquals(3300, first.items().getFirst().amount());
        assertTrue(first.items().getFirst().returnable());
        long itemId = first.items().getFirst().cartItemId();
        assertEquals(3300, jdbc.queryForObject("SELECT price_when_added FROM ec.cart_items WHERE cart_item_id=?",
                Integer.class, itemId));
        assertEquals("guest", jdbc.queryForObject("SELECT created_by FROM ec.cart_items WHERE cart_item_id=?",
                String.class, itemId));
        jdbc.update("UPDATE ec.inventories SET stock_qty=10 WHERE sku_id=?", sku.id());
        jdbc.update("UPDATE ec.prices SET amount=3500 WHERE sku_id=? AND price_code='20'", sku.id());
        var cached = reader.snapshot(owner).orElseThrow();
        assertEquals(7000, reader.display(owner, cached, NOW).itemTotal());
        mutate(owner, () -> writer.change(owner, itemId, 3, NOW));
        assertEquals(3, read(owner).items().getFirst().quantity());
        assertEquals(3300, jdbc.queryForObject("SELECT price_when_added FROM ec.cart_items WHERE cart_item_id=?",
                Integer.class, itemId), "PATCH preserves original price");
        assertTrue(reader.header(owner).orElseThrow().version() > cached.version());
        assertEquals("E1005", assertThrows(BusinessException.class,
                () -> mutate(owner, () -> writer.add(owner, sku.code(), 3, NOW))).code());
        assertEquals(3, read(owner).items().getFirst().quantity());
        assertEquals("E0004", assertThrows(BusinessException.class,
                () -> mutate(unknown, () -> writer.delete(unknown, itemId, NOW))).code());
        mutate(owner, () -> writer.delete(owner, itemId, NOW));
        assertTrue(read(owner).items().isEmpty());
        assertEquals(owner.guestCartId(), read(owner).cartId());
        assertEquals("guest", jdbc.queryForObject("SELECT deleted_by FROM ec.cart_items WHERE cart_item_id=?",
                String.class, itemId));
        assertEquals("E0004", assertThrows(BusinessException.class,
                () -> mutate(owner, () -> writer.delete(owner, itemId, NOW))).code());
    }

    @Test void concurrentFirstMemberAddsReuseSingleCartAndPreserveQuantity() throws Exception {
        var sku = sku(20, 20);
        long member = member();
        var owner = new CartOwner(member, UUID.randomUUID());
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            var f1 = pool.submit(() -> { start.await(); return mutate(owner, () -> writer.add(owner, sku.code(), 1, NOW)); });
            var f2 = pool.submit(() -> { start.await(); return mutate(owner, () -> writer.add(owner, sku.code(), 2, NOW)); });
            start.countDown();
            var r1 = f1.get(20, TimeUnit.SECONDS);
            var r2 = f2.get(20, TimeUnit.SECONDS);
            assertEquals(r1.cartId(), r2.cartId());
            assertFalse(r1.newGuestCart());
            assertEquals(3, read(owner).items().getFirst().quantity());
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ec.carts WHERE member_id=? AND deleted_at IS NULL",
                    Integer.class, member));
            var guest = new CartOwner(null, r1.cartId());
            assertTrue(reader.snapshot(guest).isEmpty());
            assertEquals("E0004", assertThrows(BusinessException.class, () -> mutate(guest,
                    () -> writer.change(guest, read(owner).items().getFirst().cartItemId(), 1, NOW))).code());
        }
    }

    @Test void couponExcludesProductsAndDoesNotConsumeUsage() {
        long member = member();
        var owner = new CartOwner(member, null);
        var first = sku(5, 10);
        var second = sku(5, 10);
        var added = mutate(owner, () -> writer.add(owner, first.code(), 2, NOW));
        mutate(owner, () -> writer.add(owner, second.code(), 1, NOW));
        long coupon = jdbc.queryForObject("""
                INSERT INTO ec.coupons(coupon_code,name,discount_code,discount_value,min_amount,
                    usage_limit,used_count,start_at,end_at,is_active,created_by,updated_by)
                VALUES (?,'test','20',10,9000,1,0,'2026-12-01','2027-02-01',true,'test','test') RETURNING coupon_id
                """, Long.class, code());
        jdbc.update("INSERT INTO ec.coupon_excluded_products(coupon_id,product_id,created_by,updated_by)"
                + " VALUES (?,?,'test','test')", coupon, second.productId());
        jdbc.update("UPDATE ec.carts SET coupon_id=?,version=version+1 WHERE cart_id=?", coupon, added.cartId());
        var result = read(owner);
        assertEquals(9900, result.itemTotal());
        assertEquals(660, result.couponDiscount());
        assertNull(result.couponErrorCode());
        assertEquals(0, jdbc.queryForObject("SELECT used_count FROM ec.coupons WHERE coupon_id=?", Integer.class, coupon));
        jdbc.update("UPDATE ec.coupons SET used_count=1 WHERE coupon_id=?", coupon);
        result = read(owner);
        assertEquals("E3003", result.couponErrorCode());
        assertEquals(0, result.couponDiscount());
        assertEquals(coupon, jdbc.queryForObject("SELECT coupon_id FROM ec.carts WHERE cart_id=?", Long.class, added.cartId()));
    }

    @Test void couponApplicationAndPreviewPreserveUsagePointsAndInventory() {
        long member = member();
        var owner = new CartOwner(member, null);
        assertEquals("E0004", assertThrows(BusinessException.class,
                () -> mutate(owner, () -> writer.applyCoupon(owner, "NOT-FOUND", NOW))).code());
        var sku = sku(5, 10);
        var added = mutate(owner, () -> writer.add(owner, sku.code(), 2, NOW));
        String code = code();
        long coupon = jdbc.queryForObject("""
                INSERT INTO ec.coupons(coupon_code,name,discount_code,discount_value,min_amount,
                    usage_limit,used_count,start_at,end_at,is_active,created_by,updated_by)
                VALUES (?,'test','20',10,5000,1,0,'2026-12-01','2027-02-01',true,'test','test') RETURNING coupon_id
                """, Long.class, code);
        int version = reader.header(owner).orElseThrow().version();
        mutate(owner, () -> writer.applyCoupon(owner, code, NOW));
        assertEquals(660, read(owner).couponDiscount());
        assertEquals(code, read(owner).couponCode());
        assertTrue(reader.header(owner).orElseThrow().version() > version);
        assertEquals("E3001", assertThrows(BusinessException.class,
                () -> mutate(owner, () -> writer.applyCoupon(owner, "NOT-FOUND", NOW))).code());
        assertEquals(code, read(owner).couponCode());
        assertEquals("E0002", assertThrows(BusinessException.class,
                () -> mutate(new CartOwner(null, added.cartId()),
                        () -> writer.applyCoupon(new CartOwner(null, added.cartId()), code, NOW))).code());

        jdbc.update("UPDATE ec.prices SET amount=3500 WHERE sku_id=? AND price_code='20'", sku.id());
        jdbc.update("UPDATE ec.members SET point_balance=500 WHERE member_id=?", member);
        var preview = context.getBean(OrderPreviewService.class);
        var result = preview.preview(owner, "1000001", 500, NOW);
        assertEquals(7000, result.itemTotal());
        assertEquals(700, result.couponDiscount());
        assertEquals(5800, result.payTotal());
        assertEquals(527, result.taxTotal());
        assertEquals(3300, result.priceChanges().getFirst().oldAmount());
        assertEquals(3500, result.priceChanges().getFirst().newAmount());
        assertEquals(result.quoteHash(), preview.preview(owner, "1000001", 500, NOW).quoteHash());
        assertEquals(0, jdbc.queryForObject("SELECT used_count FROM ec.coupons WHERE coupon_id=?", Integer.class, coupon));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM ec.coupon_uses WHERE coupon_id=?", Integer.class, coupon));
        assertEquals(0, jdbc.queryForObject("SELECT allocated_qty FROM ec.inventories WHERE sku_id=?", Integer.class, sku.id()));
        assertEquals(500, jdbc.queryForObject("SELECT point_balance FROM ec.members WHERE member_id=?", Integer.class, member));
        assertEquals("E3004", assertThrows(BusinessException.class,
                () -> preview.preview(owner, "1000001", 501, NOW)).code());
        assertEquals("E1004", assertThrows(BusinessException.class,
                () -> preview.preview(new CartOwner(null, added.cartId()), "1000001", 0, NOW)).code());
        jdbc.update("UPDATE ec.inventories SET stock_qty=1 WHERE sku_id=?", sku.id());
        assertEquals("E1001", assertThrows(BusinessException.class,
                () -> preview.preview(owner, "1000001", 0, NOW)).code());
        jdbc.update("UPDATE ec.inventories SET stock_qty=10 WHERE sku_id=?", sku.id());
        jdbc.update("UPDATE ec.coupons SET used_count=1 WHERE coupon_id=?", coupon);
        assertEquals("E3003", assertThrows(BusinessException.class,
                () -> mutate(owner, () -> writer.applyCoupon(owner, code, NOW))).code());
        mutate(owner, () -> writer.applyCoupon(owner, null, NOW));
        assertNull(read(owner).couponCode());
        assertEquals(0, read(owner).couponDiscount());
    }

    private CartView read(CartOwner owner) {
        return reader.display(owner, reader.snapshot(owner).orElseThrow(), NOW);
    }

    private static <T> T mutate(CartOwner owner, Supplier<T> work) {
        return OperationAuditContext.asActor(owner.actor(), NOW, work);
    }

    private record TestSku(long id, long productId, String code) {}
    private TestSku sku(int maxQty, int stock) {
        long product = jdbc.queryForObject("""
                INSERT INTO ec.products(product_code,name,publish_code,max_qty,created_by,updated_by)
                VALUES (?,'Test product','20',?,'test','test') RETURNING product_id
                """, Long.class, code(), maxQty);
        String code = code();
        long sku = jdbc.queryForObject("""
                INSERT INTO ec.skus(sku_code,product_id,is_active,color,size,created_by,updated_by)
                VALUES (?,?,true,'white','M','test','test') RETURNING sku_id
                """, Long.class, code, product);
        jdbc.update("""
                INSERT INTO ec.prices(sku_id,price_code,amount,start_at,created_by,updated_by)
                VALUES (?,'10',3900,'2026-11-01','test','test'), (?,'20',3300,'2026-12-01','test','test')
                """, sku, sku);
        jdbc.update("INSERT INTO ec.inventories(sku_id,stock_qty,allocated_qty,created_by,updated_by)"
                + " VALUES (?,?,0,'test','test')", sku, stock);
        return new TestSku(sku, product, code);
    }

    private long member() {
        return jdbc.queryForObject("""
                INSERT INTO ec.members(email,full_name,status_code,created_by,updated_by)
                VALUES (?,'Test member','20','test','test') RETURNING member_id
                """, Long.class, code()+"@example.test");
    }

    private static String code() { return "T-" + UUID.randomUUID().toString().substring(0, 16); }

    @Configuration(proxyBeanMethods = false)
    @EnableJpaRepositories(basePackageClasses = CartRepository.class)
    @EnableTransactionManagement
    @Import(OperationAuditContext.class)
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource(MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                    MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"), MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"));
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan(Cart.class.getPackageName());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(java.util.Map.of("hibernate.hbm2ddl.auto", "validate"));
            return factory;
        }
        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
        @Bean CartMutationService writer(CartRepository carts, CartItemRepository items, CartCatalogRepository catalog,
                PriceRepository prices, CartReadService reader) {
            return new CartMutationService(carts, items, catalog, prices, reader);
        }
        @Bean OrderPreviewService preview(CartReadService reader, MemberRepository members) {
            return new OrderPreviewService(reader, members, new CheckoutPricing(
                    new ShippingPolicy(550, 1100, 5000, List.of("900")), 10));
        }
        @Bean CartReadService reader(CartRepository carts, CartCatalogRepository catalog,
                ProductImageRepository images, PriceRepository prices, InventoryRepository inventories, CouponRepository coupons) {
            return new CartReadService(carts, catalog, images, prices, inventories, coupons);
        }
    }
}
