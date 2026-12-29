package test.nexaluvia.ecapi.core.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.hibernate.Session;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import test.nexaluvia.ecapi.core.entity.Category;
import test.nexaluvia.ecapi.core.repository.CategoryRepository;
import test.nexaluvia.ecapi.core.repository.CategoryRow;
import test.nexaluvia.ecapi.core.service.CategoryQueryService;

class CategoryRepositoryTest {

    @Test
    void validatesMappingAndLoadsOnlyNonDeletedRows() {
        MigrationMain.main(new String[0]);
        var config = new Configuration()
                .addAnnotatedClass(Category.class)
                .setProperty("hibernate.connection.url",
                        MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_JDBC_URL"))
                .setProperty("hibernate.connection.username",
                        MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_USER"))
                .setProperty("hibernate.connection.password",
                        MigrationMain.requiredEnv("NEXALUVIA_MIGRATION_PASSWORD"))
                .setProperty("hibernate.hbm2ddl.auto", "validate");
        try (var factory = config.buildSessionFactory(); var session = factory.openSession()) {
            var tx = session.beginTransaction();
            try {
                long active = insert(session, null, true, false);
                long inactive = insert(session, active, false, false);
                long hidden = insert(session, inactive, true, false);
                long deleted = insert(session, null, true, true);
                long orphan = insert(session, deleted, true, false);
                var repository = new JpaRepositoryFactory(session).getRepository(CategoryRepository.class);
                var service = new CategoryQueryService(repository);
                var admin = service.findForAdmin();
                assertTrue(ids(admin).containsAll(List.of(active, inactive, hidden, orphan)));
                assertFalse(ids(admin).contains(deleted));
                assertEquals(new CategoryRow(active, null, "Test category", 1, true, 3),
                        admin.stream().filter(row -> row.categoryId() == active).findFirst().orElseThrow());
                var customer = ids(service.findForCustomer());
                assertTrue(customer.contains(active));
                assertFalse(customer.stream().anyMatch(List.of(inactive, hidden, deleted, orphan)::contains));
            } finally {
                tx.rollback();
            }
        }
    }

    private static long insert(Session session, Long parent, boolean active, boolean deleted) {
        return session.doReturningWork(connection -> {
            try (var statement = connection.prepareStatement("""
                    INSERT INTO ec.categories(parent_id,name,sort_no,is_active,version,
                        created_by,updated_by,deleted_at)
                    VALUES (?, 'Test category', 1, ?, 3, 'test', 'test',
                        CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END)
                    RETURNING category_id
                    """)) {
                statement.setObject(1, parent, java.sql.Types.BIGINT);
                statement.setBoolean(2, active);
                statement.setBoolean(3, deleted);
                try (var rows = statement.executeQuery()) {
                    assertTrue(rows.next());
                    return rows.getLong(1);
                }
            }
        });
    }

    private static List<Long> ids(List<CategoryRow> rows) {
        return rows.stream().map(CategoryRow::categoryId).toList();
    }
}
