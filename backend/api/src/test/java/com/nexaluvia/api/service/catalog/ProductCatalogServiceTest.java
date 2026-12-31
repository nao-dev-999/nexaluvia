package com.nexaluvia.api.service.catalog;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.client.search.ProductSearchClient;
import com.nexaluvia.core.client.search.ProductSearchCriteria;
import com.nexaluvia.core.client.search.SearchIndexException;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.catalog.ProductReadService;
import com.nexaluvia.core.service.catalog.ProductSearchFallbackService;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductCatalogServiceTest {
    private static ProductSearchCriteria criteria(List<String> words) {
        return new ProductSearchCriteria(words, null, null, null, List.of(), List.of(), false,
                ProductSearchCriteria.Sort.NEW, 1, 20);
    }

    @Test
    void preservesIndexTotalWhenStaleItemsHaveBeenRemoved() {
        var reader = new StubReader();
        var service = new ProductCatalogService(reader,
                c -> new ProductSearchClient.Result(List.of(3L, 5L), 50, List.of("白"), List.of("M")), null);
        var result = service.search(criteria(List.of("shirt")));
        assertEquals(List.of(3L, 5L), reader.ids);
        assertEquals(50L, result.total());
        assertEquals(1, result.items().size());
        assertEquals(List.of("白"), result.colorOptions());
    }

    @Test
    void fallsBackOnlyWhenNoKeyword() {
        var fallback = new StubFallback();
        var service = new ProductCatalogService(new StubReader(), c -> {
            throw new SearchIndexException("unavailable", false);
        }, fallback);
        assertEquals(2, service.search(criteria(List.of())).total());
        assertEquals(1, fallback.calls);
        var error = assertThrows(BusinessException.class, () -> service.search(criteria(List.of("shirt"))));
        assertEquals("E0008", error.code());
        assertEquals(1, fallback.calls);
    }

    private static final class StubReader extends ProductReadService {
        List<Long> ids;

        StubReader() { super(null, null, null, null, null, Clock.systemUTC()); }

        @Override public List<Summary> summaries(List<Long> ids) {
            this.ids = ids;
            return List.of(new Summary(ids.getFirst(), "test", 100, false, null, true));
        }
    }

    private static final class StubFallback extends ProductSearchFallbackService {
        int calls;
        StubFallback() { super(null, Clock.systemUTC()); }

        @Override public ProductSearchClient.Result search(ProductSearchCriteria criteria) {
            calls++;
            return new ProductSearchClient.Result(List.of(9L), 2, List.of(), List.of());
        }
    }
}
