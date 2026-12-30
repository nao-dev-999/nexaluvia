package com.nexaluvia.core.client.search;

import java.util.List;

public record ProductSearchDocument(
        long productId, String productCode, String name, String description, String publishedAt,
        List<Long> categoryIds, List<String> categoryNames, List<String> skuCodes,
        List<String> colors, List<String> sizes, int amount, boolean available, String imageKey) {
    public ProductSearchDocument {
        categoryIds = List.copyOf(categoryIds);
        categoryNames = List.copyOf(categoryNames);
        skuCodes = List.copyOf(skuCodes);
        colors = List.copyOf(colors);
        sizes = List.copyOf(sizes);
    }
}
