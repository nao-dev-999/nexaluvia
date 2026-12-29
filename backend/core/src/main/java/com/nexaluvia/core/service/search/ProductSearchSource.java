package com.nexaluvia.core.service.search;

import java.time.Instant;
import java.util.List;

/** Detached data; each page must be read in its own completed transaction.
 * Ancestor categories and effective SKU prices (BR-002) are resolved by the source.
 */
@FunctionalInterface
public interface ProductSearchSource {
    List<Product> readAfter(long productId, int limit, Instant runAt);

    record Product(long id, boolean published, String code, String name, String description,
                   Instant publishedAt, List<Category> categories, List<Sku> skus, List<Image> images) {
        public Product {
            categories = List.copyOf(categories);
            skus = List.copyOf(skus);
            images = List.copyOf(images);
        }
    }

    record Category(long id, String name) {}
    record Sku(String code, String color, String size, boolean selling, Integer effectiveAmount,
               int stock, int reserved) {}
    record Image(int displayOrder, String key) {}
}
