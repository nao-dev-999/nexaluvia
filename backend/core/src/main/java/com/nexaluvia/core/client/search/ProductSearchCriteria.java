package com.nexaluvia.core.client.search;

import java.util.List;

public record ProductSearchCriteria(List<String> keywords, Long categoryId, Integer priceMin, Integer priceMax,
        List<String> colors, List<String> sizes, boolean inStock, Sort sort, int page, int size) {
    public enum Sort { RECOMMEND, NEW, PRICE_ASC, PRICE_DESC }

    public ProductSearchCriteria {
        keywords = List.copyOf(keywords);
        colors = List.copyOf(colors);
        sizes = List.copyOf(sizes);
    }

    public int offset() {
        return Math.multiplyExact(page - 1, size);
    }
}
