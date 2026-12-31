package com.nexaluvia.api.service.catalog;

import com.nexaluvia.api.database.CustomerReadRouting;
import com.nexaluvia.core.repository.CategoryRow;
import com.nexaluvia.core.service.CategoryQueryService;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** AP0003: only the customer path may use cached data or a reader transaction. */
@Service
@Profile("database")
public class CategoryReadService {
    private final CategoryQueryService query;
    private final CategoryCache cache;

    public CategoryReadService(CategoryQueryService query, CategoryCache cache) {
        this.query = query;
        this.cache = cache;
    }

    public List<CategoryView> findCategories(boolean administrator) {
        if (administrator) return toViews(query.findForAdmin());

        return cache.get().orElseGet(() -> {
            List<CategoryView> items = CustomerReadRouting.read("AP0003",
                    () -> toViews(query.findForCustomer()));
            cache.put(items);
            return items;
        });
    }

    private static List<CategoryView> toViews(List<CategoryRow> rows) {
        return rows.stream().map(row -> new CategoryView(row.categoryId(), row.parentId(),
                row.name(), row.sortNo(), row.active(), row.version())).toList();
    }
}
