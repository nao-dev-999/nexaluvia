package com.nexaluvia.api.controller.catalog;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nexaluvia.api.service.catalog.ProductCatalogService;
import java.util.List;

public record ProductSearchResponse(List<Item> items, List<String> colorOptions, List<String> sizeOptions,
        long total, int page) {
    static ProductSearchResponse from(ProductCatalogService.SearchResult result) {
        return new ProductSearchResponse(result.items().stream().map(i -> new Item(i.productId(), i.name(),
                i.amount(), i.hasPriceRange(), i.imageKey(), i.available())).toList(),
                result.colorOptions(), result.sizeOptions(), result.total(), result.page());
    }

    public record Item(long productId, String name, int amount, boolean hasPriceRange,
            @JsonInclude(JsonInclude.Include.ALWAYS) String imageKey, boolean available) {}
}
