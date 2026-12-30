package com.nexaluvia.core.service.search;

import com.nexaluvia.core.client.search.ProductSearchDocument;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ProductSearchProjector {
    private ProductSearchProjector() {}

    public static Optional<ProductSearchDocument> project(ProductSearchSource.Product product) {
        if (!product.published()) {
            return Optional.empty();
        }
        var selling = product.skus().stream().filter(ProductSearchSource.Sku::selling).toList();
        var amount = selling.stream().map(ProductSearchSource.Sku::effectiveAmount)
                .filter(Objects::nonNull).mapToInt(Integer::intValue).min();
        if (amount.isEmpty()) {
            return Optional.empty();
        }
        if (amount.getAsInt() < 0) {
            throw new IllegalArgumentException("Negative effective price");
        }
        boolean available = selling.stream().anyMatch(sku -> (long) sku.stock() - sku.reserved() >= 1);
        String image = product.images().stream()
                .min(Comparator.comparingInt(ProductSearchSource.Image::displayOrder)
                        .thenComparing(ProductSearchSource.Image::key))
                .map(ProductSearchSource.Image::key).orElse(null);
        return Optional.of(new ProductSearchDocument(product.id(), product.code(), product.name(),
                product.description(), product.publishedAt().toString(),
                product.categories().stream().map(ProductSearchSource.Category::id).distinct().toList(),
                distinct(product.categories().stream().map(ProductSearchSource.Category::name).toList()),
                distinct(selling.stream().map(ProductSearchSource.Sku::code).toList()),
                distinct(selling.stream().map(ProductSearchSource.Sku::color).toList()),
                distinct(selling.stream().map(ProductSearchSource.Sku::size).toList()),
                amount.getAsInt(), available, image));
    }

    private static List<String> distinct(List<String> values) {
        return values.stream().filter(Objects::nonNull).filter(value -> !value.isBlank()).distinct().toList();
    }
}
