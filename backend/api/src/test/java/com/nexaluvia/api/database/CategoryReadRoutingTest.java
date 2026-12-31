package com.nexaluvia.api.database;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.api.service.catalog.CategoryCache;
import com.nexaluvia.api.service.catalog.CategoryReadService;
import com.nexaluvia.api.service.catalog.CategoryView;
import com.nexaluvia.core.repository.CategoryRow;
import com.nexaluvia.core.service.CategoryQueryService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CategoryReadRoutingTest {
    @Test
    void readerIsSelectedBeforeCustomerQueryOnlyAndClearedBeforeCacheWrite() {
        var query = new CategoryQueryService(null) {
            @Override public List<CategoryRow> findForCustomer() {
                assertTrue(CustomerReadRouting.readerSelected());
                return List.of();
            }

            @Override public List<CategoryRow> findForAdmin() {
                assertFalse(CustomerReadRouting.readerSelected());
                return List.of();
            }
        };
        var cache = new CategoryCache(null, null) {
            @Override public Optional<List<CategoryView>> get() {
                assertFalse(CustomerReadRouting.readerSelected());
                return Optional.empty();
            }

            @Override public void put(List<CategoryView> items) {
                assertFalse(CustomerReadRouting.readerSelected());
            }
        };
        var service = new CategoryReadService(query, cache);
        service.findCategories(false);
        assertFalse(CustomerReadRouting.readerSelected());
        service.findCategories(true);
        assertFalse(CustomerReadRouting.readerSelected());
    }
}
