package test.nexaluvia.ecapi.core.service;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;
import test.nexaluvia.ecapi.core.repository.CategoryRepository;
import test.nexaluvia.ecapi.core.repository.CategoryRow;

/**
 * AP0003 database query logic only. Authentication, cache, data-source routing and
 * Spring bean registration belong to the API integration step.
 */
public class CategoryQueryService {

    private static final Comparator<CategoryRow> ORDER = Comparator
            .comparing(CategoryRow::parentId, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingInt(CategoryRow::sortNo)
            .thenComparingLong(CategoryRow::categoryId);

    private final CategoryRepository repository;

    public CategoryQueryService(CategoryRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<CategoryRow> findForCustomer() {
        List<CategoryRow> rows = repository.findAllRows();
        Map<Long, CategoryRow> byId = rows.stream()
                .collect(Collectors.toMap(CategoryRow::categoryId, Function.identity()));
        return rows.stream()
                .filter(row -> hasActiveAncestry(row, byId))
                .sorted(ORDER)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryRow> findForAdmin() {
        return repository.findAllRows().stream().sorted(ORDER).toList();
    }

    private static boolean hasActiveAncestry(CategoryRow row, Map<Long, CategoryRow> byId) {
        var visited = new HashSet<Long>();
        CategoryRow current = row;
        while (current != null) {
            if (!current.active() || !visited.add(current.categoryId())) {
                return false;
            }
            if (current.parentId() == null) {
                return true;
            }
            current = byId.get(current.parentId());
        }
        // Missing (including soft-deleted) parents must not expose descendants.
        return false;
    }
}
