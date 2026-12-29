package test.nexaluvia.ecapi.core.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import test.nexaluvia.ecapi.core.repository.CategoryRow;

class CategoryQueryServiceTest {

    @Test
    void customerExcludesInactiveAncestorsAndSortsRemainingRows() {
        var service = service(row(8, 1L, 2, true), row(1, null, 1, true),
                row(4, 2L, 1, true), row(2, null, 2, false),
                row(5, 4L, 1, true), row(7, 1L, 1, true),
                row(6, 1L, 1, true), row(3, 1L, 0, false));
        assertEquals(List.of(6L, 7L, 8L, 1L), ids(service.findForCustomer()));
    }

    @Test
    void adminIncludesInactiveCategoriesAndUsesSameOrder() {
        var service = service(row(3, 1L, 2, false), row(2, 1L, 1, true),
                row(1, null, 1, false));
        assertEquals(List.of(2L, 3L, 1L), ids(service.findForAdmin()));
    }

    @Test
    void missingParentAndCyclesAreNotExposedToCustomers() {
        var service = service(row(1, 99L, 1, true), row(2, 3L, 1, true),
                row(3, 2L, 1, true), row(4, 4L, 1, true));
        assertTrue(service.findForCustomer().isEmpty());
        assertEquals(4, service.findForAdmin().size());
    }

    @Test
    void emptyRepositoryReturnsEmptyLists() {
        var service = service();
        assertTrue(service.findForAdmin().isEmpty());
        assertTrue(service.findForCustomer().isEmpty());
    }

    private static CategoryQueryService service(CategoryRow... rows) {
        return new CategoryQueryService(() -> List.of(rows));
    }

    private static CategoryRow row(long id, Long parentId, int sortNo, boolean active) {
        return new CategoryRow(id, parentId, "category-" + id, sortNo, active, 1);
    }

    private static List<Long> ids(List<CategoryRow> rows) {
        return rows.stream().map(CategoryRow::categoryId).toList();
    }
}
