package com.nexaluvia.core.migration;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.client.search.ProductSearchCriteria;
import com.nexaluvia.core.entity.*;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.*;
import com.nexaluvia.core.service.catalog.ProductReadService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class ProductCatalogRepositoryTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void loadsActualEntitiesAndFallbackFacetsFromPostgres() {
        MigrationMain.main(new String[0]);
        var source = new DriverManagerDataSource(
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"));
        var config = new Configuration().addAnnotatedClass(Product.class).addAnnotatedClass(Sku.class)
                .addAnnotatedClass(Price.class).addAnnotatedClass(Inventory.class)
                .addAnnotatedClass(ProductImage.class).setProperty("hibernate.hbm2ddl.auto", "validate");
        config.getProperties().put("hibernate.connection.datasource", source);
        try (var factory = config.buildSessionFactory(); var session = factory.openSession()) {
            var tx = session.beginTransaction();
            try {
                session.doWork(connection -> {
                    var ds = new SingleConnectionDataSource(connection, true);
                    var jdbc = new JdbcTemplate(ds);
                    long parent = category(jdbc, null);
                    long child = category(jdbc, parent);
                    long first = product(jdbc, child, "TEST-P-CAT-1", "20");
                    long second = product(jdbc, child, "TEST-P-CAT-2", "20");
                    long hidden = product(jdbc, child, "TEST-P-CAT-3", "30");
                    sku(jdbc, first, "TEST-CAT-S1", "白", 3900, 3300, 5, 1);
                    sku(jdbc, first, "TEST-CAT-S2", "紺", 4500, null, 5, 5);
                    sku(jdbc, second, "TEST-CAT-S3", "赤", 2000, null, 0, 0);
                    sku(jdbc, hidden, "TEST-CAT-S4", "赤", 100, null, 1, 0);
                    jdbc.update("INSERT INTO ec.product_images(product_id,s3_key,sort_no,created_by,updated_by)"
                            + " VALUES (?, 'later', 2, 'test','test'), (?, 'first', 1, 'test','test')", first, first);
                    var repositories = new JpaRepositoryFactory(session);
                    var read = new ProductReadService(repositories.getRepository(ProductRepository.class),
                            repositories.getRepository(ProductImageRepository.class), repositories.getRepository(SkuRepository.class),
                            repositories.getRepository(PriceRepository.class), repositories.getRepository(InventoryRepository.class),
                            Clock.fixed(NOW, ZoneOffset.UTC));
                    var detail = read.detail(first);
                    assertEquals(2, detail.skus().size());
                    assertEquals(3300, detail.skus().getFirst().amount());
                    assertEquals(3900, detail.skus().getFirst().regularAmount());
                    assertTrue(detail.skus().getFirst().available());
                    assertFalse(detail.skus().getLast().available());
                    assertEquals("first", detail.images().getFirst().imageKey());
                    assertEquals("E0004", assertThrows(BusinessException.class, () -> read.detail(hidden)).code());
                    var summaries = read.summaries(List.of(second, hidden, first));
                    assertEquals(List.of(second, first), summaries.stream().map(ProductReadService.Summary::productId).toList());
                    assertTrue(summaries.getLast().hasPriceRange());
                    assertEquals("first", summaries.getLast().imageKey());
                    var fallback = new ProductSearchFallbackRepository(ds);
                    var criteria = new ProductSearchCriteria(List.of(), parent, null, null, List.of("白"),
                            List.of(), true, ProductSearchCriteria.Sort.PRICE_ASC, 1, 20);
                    var result = fallback.search(criteria, NOW);
                    assertEquals(List.of(first), result.ids());
                    assertEquals(1, result.total());
                    assertEquals(3, result.colors().size(), "facets ignore color and stock filters");
                    assertTrue(result.colors().containsAll(List.of("白", "紺", "赤")));
                });
            } finally {
                tx.rollback();
            }
        }
    }

    private static long category(JdbcTemplate jdbc, Long parent) {
        return jdbc.queryForObject("INSERT INTO ec.categories(parent_id,name,sort_no,is_active,created_by,updated_by)"
                + " VALUES (?, 'test category', 1,true,'test','test') RETURNING category_id", Long.class, parent);
    }

    private static long product(JdbcTemplate jdbc, long category, String code, String publish) {
        long id = jdbc.queryForObject("INSERT INTO ec.products(product_code,name,publish_code,published_at,created_by,updated_by)"
                + " VALUES (?, 'test product', ?, '2026-09-01T00:00:00Z','test','test') RETURNING product_id",
                Long.class, code, publish);
        jdbc.update("INSERT INTO ec.product_categories(product_id,category_id,created_by,updated_by)"
                + " VALUES (?,?,'test','test')", id, category);
        return id;
    }

    private static void sku(JdbcTemplate jdbc, long product, String code, String color, int amount,
            Integer sale, int stock, int allocated) {
        long id = jdbc.queryForObject("INSERT INTO ec.skus(product_id,sku_code,color,size,is_active,created_by,updated_by)"
                + " VALUES (?,?,?,'M',true,'test','test') RETURNING sku_id", Long.class, product, code, color);
        jdbc.update("INSERT INTO ec.prices(sku_id,price_code,amount,start_at,created_by,updated_by)"
                + " VALUES (?,'10',?,'2026-09-01T00:00:00Z','test','test')", id, amount);
        if (sale != null) {
            jdbc.update("INSERT INTO ec.prices(sku_id,price_code,amount,start_at,end_at,created_by,updated_by)"
                    + " VALUES (?,'20',?,'2026-11-30T00:00:00Z','2026-12-07T00:00:00Z','test','test')", id, sale);
        }
        jdbc.update("INSERT INTO ec.inventories(sku_id,stock_qty,allocated_qty,created_by,updated_by)"
                + " VALUES (?,?,?,'test','test')", id, stock, allocated);
    }
}
