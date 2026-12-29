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
import test.nexaluvia.ecapi.core.entity.Category;

/**
 * AP0003 database query logic only. Authentication, cache, data-source routing and
 * Spring bean registration belong to the API integration step.
 */
public class CategoryQueryService {

    private static final Comparator<Category> ORDER = Comparator
            .comparing(Category::getParentId, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingInt(Category::getSortNo)
            .thenComparingLong(Category::getCategoryId);

    private final CategoryRepository repository;

    public CategoryQueryService(CategoryRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<CategoryRow> findForCustomer() {
        List<Category> rows = repository.findAll();
        Map<Long, Category> byId = rows.stream()
                .collect(Collectors.toMap(Category::getCategoryId, Function.identity()));
        return rows.stream()
                .filter(row -> hasActiveAncestry(row, byId))
                .sorted(ORDER)
                .map(this::toRow)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryRow> findForAdmin() {
        return repository.findAll().stream().sorted(ORDER).map(this::toRow).toList();
    }

    private static boolean hasActiveAncestry(Category row, Map<Long, Category> byId) {
        var visited = new HashSet<Long>();
        Category current = row;
        while (current != null) {
            if (!current.isActive() || !visited.add(current.getCategoryId())) {
                return false;
            }
            if (current.getParentId() == null) {
                return true;
            }
            current = byId.get(current.getParentId());
        }
        // Missing (including soft-deleted) parents must not expose descendants.
        return false;
    }

    private CategoryRow toRow(Category category) {
        return new CategoryRow(
                category.getCategoryId(),
                category.getParentId(),
                category.getName(),
                category.getSortNo(),
                category.isActive(),
                category.getVersion()
        );
    }
}
