package com.nexaluvia.core.service.catalog;

import com.nexaluvia.core.client.search.ProductSearchClient;
import com.nexaluvia.core.client.search.ProductSearchCriteria;
import com.nexaluvia.core.repository.ProductSearchFallbackRepository;
import java.time.Clock;
import org.springframework.transaction.annotation.Transactional;

public class ProductSearchFallbackService {
    private final ProductSearchFallbackRepository repository;
    private final Clock clock;

    public ProductSearchFallbackService(ProductSearchFallbackRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ProductSearchClient.Result search(ProductSearchCriteria criteria) {
        return repository.search(criteria, clock.instant());
    }
}
