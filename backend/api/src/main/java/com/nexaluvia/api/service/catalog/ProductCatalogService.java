package com.nexaluvia.api.service.catalog;

import com.nexaluvia.api.database.CustomerReadRouting;
import com.nexaluvia.core.client.search.ProductSearchClient;
import com.nexaluvia.core.client.search.SearchIndexException;
import com.nexaluvia.core.component.ApplicationWarningLog;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.catalog.ProductReadService;
import com.nexaluvia.core.client.search.ProductSearchCriteria;
import com.nexaluvia.core.service.catalog.ProductSearchFallbackService;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** OpenSearch runs outside DB transactions; current display values use the writer. */
@Service
@Profile("database")
public class ProductCatalogService {
    public record SearchResult(List<ProductReadService.Summary> items, List<String> colorOptions,
            List<String> sizeOptions, long total, int page) {}

    private final ProductReadService reader;
    private final ProductSearchClient search;
    private final ProductSearchFallbackService fallback;

    public ProductCatalogService(ProductReadService reader, ProductSearchClient search,
            ProductSearchFallbackService fallback) {
        this.reader = reader;
        this.search = search;
        this.fallback = fallback;
    }

    public ProductReadService.Detail detail(long productId) {
        return CustomerReadRouting.read("AP0002", () -> reader.detail(productId));
    }

    public SearchResult search(ProductSearchCriteria criteria) {
        ProductSearchClient.Result matches;
        try {
            matches = search.search(criteria);
        } catch (SearchIndexException unavailable) {
            if (!criteria.keywords().isEmpty()) throw new BusinessException("E0008");
            ApplicationWarningLog.continuedAfterFailure(getClass(),
                    ApplicationWarningLog.ContinuedFailure.OPENSEARCH, unavailable);
            matches = fallback.search(criteria);
        }
        return new SearchResult(reader.summaries(matches.ids()), matches.colors(), matches.sizes(), matches.total(),
                criteria.page());
    }
}
