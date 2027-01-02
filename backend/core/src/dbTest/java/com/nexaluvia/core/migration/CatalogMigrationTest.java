package com.nexaluvia.core.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CatalogMigrationTest {

    @BeforeAll
    static void migrate() {
        MigrationMain.main(new String[0]);
    }

    @Test
    void migrationsAreRepeatableAndTablesExist() throws SQLException {
        assertEquals(0, MigrationMain.configuredFlyway().migrate().migrationsExecuted);
        try (var connection = connection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("""
                        SELECT table_name FROM information_schema.tables
                        WHERE table_schema = 'ec' AND table_type = 'BASE TABLE'
                        """)) {
            var tables = new HashSet<String>();
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
            assertTrue(tables.containsAll(Set.of("products", "categories", "product_images",
                    "skus", "product_categories", "inventories", "prices",
                    "orders", "order_items", "order_status_logs", "payments", "point_entries", "coupon_uses")));
        }
    }

    @Test
    void productCodeIsUniqueOnlyForActiveRows() throws SQLException {
        try (var connection = connection()) {
            long first = insertProduct(connection, "TEST-P");
            assertSqlState(connection, "23505", () -> insertProduct(connection, "TEST-P"));
            execute(connection, "UPDATE ec.products SET deleted_at = CURRENT_TIMESTAMP WHERE product_id = " + first);
            assertTrue(insertProduct(connection, "TEST-P") > first);
            connection.rollback();
        }
    }

    @Test
    void productImageCannotReferenceMissingProduct() throws SQLException {
        try (var connection = connection()) {
            assertSqlState(connection, "23503", () -> execute(connection, """
                    INSERT INTO ec.product_images(product_id,s3_key,sort_no,created_by,updated_by)
                    VALUES (-1,'test-image',1,'test','test')
                    """));
            connection.rollback();
        }
    }

    @Test
    void inventoryAllocationEnforcesBoundsAndUniqueSku() throws SQLException {
        try (var connection = connection()) {
            long p = insertProduct(connection, "TEST-S");
            long sku = insertReturning(connection, """
                    INSERT INTO ec.skus(sku_code,product_id,is_active,created_by,updated_by)
                    VALUES ('TEST-SKU',%d,true,'test','test') RETURNING sku_id
                    """.formatted(p));
            String inventory = """
                    INSERT INTO ec.inventories(sku_id,stock_qty,allocated_qty,created_by,updated_by)
                    VALUES (%d,5,%d,'test','test')
                    """;
            assertSqlState(connection, "23514", () -> execute(connection, inventory.formatted(sku, -1)));
            assertSqlState(connection, "23514", () -> execute(connection, inventory.formatted(sku, 6)));
            execute(connection, inventory.formatted(sku, 5));
            assertSqlState(connection, "23505", () -> execute(connection, inventory.formatted(sku, 0)));
            connection.rollback();
        }
    }

    @Test
    void productCategoryPairIsUniqueUntilSoftDeleted() throws SQLException {
        try (var connection = connection()) {
            long p = insertProduct(connection, "TEST-C");
            long c = insertReturning(connection, """
                    INSERT INTO ec.categories(name,sort_no,is_active,created_by,updated_by)
                    VALUES ('Test category',1,true,'test','test') RETURNING category_id
                    """);
            String link = """
                    INSERT INTO ec.product_categories(product_id,category_id,created_by,updated_by)
                    VALUES (%d,%d,'test','test')
                    """.formatted(p, c);
            execute(connection, link);
            assertSqlState(connection, "23505", () -> execute(connection, link));
            execute(connection, "UPDATE ec.product_categories SET deleted_at = CURRENT_TIMESTAMP "
                    + "WHERE product_id = " + p + " AND category_id = " + c);
            execute(connection, link);
            connection.rollback();
        }
    }

    private static Connection connection() throws SQLException {
        Connection connection = DriverManager.getConnection(
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"),
                MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"));
        connection.setAutoCommit(false);
        return connection;
    }

    private static long insertProduct(Connection connection, String code) throws SQLException {
        return insertReturning(connection, """
                INSERT INTO ec.products(product_code,name,publish_code,created_by,updated_by)
                VALUES ('%s','Test product','10','test','test') RETURNING product_id
                """.formatted(code));
    }

    private static long insertReturning(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getLong(1);
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private static void assertSqlState(Connection connection, String expected, SqlOperation operation)
            throws SQLException {
        var savepoint = connection.setSavepoint();
        try {
            SQLException error = assertThrows(SQLException.class, operation::run);
            assertEquals(expected, error.getSQLState());
        } finally {
            connection.rollback(savepoint);
            connection.releaseSavepoint(savepoint);
        }
    }

    @FunctionalInterface
    private interface SqlOperation {
        void run() throws SQLException;
    }
}
