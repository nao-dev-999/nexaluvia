package com.nexaluvia.core.client.search;

import java.util.List;

@FunctionalInterface
public interface ProductSearchClient {
    Result search(ProductSearchCriteria criteria);

    record Result(List<Long> ids, long total, List<String> colors, List<String> sizes) {
        public Result {
            ids = List.copyOf(ids);
            colors = List.copyOf(colors);
            sizes = List.copyOf(sizes);
        }
    }
}
