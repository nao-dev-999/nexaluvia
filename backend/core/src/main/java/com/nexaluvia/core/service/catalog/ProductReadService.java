package com.nexaluvia.core.service.catalog;

import com.nexaluvia.core.entity.Inventory;
import com.nexaluvia.core.entity.Product;
import com.nexaluvia.core.entity.ProductImage;
import com.nexaluvia.core.entity.Sku;
import com.nexaluvia.core.entity.Price;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.InventoryRepository;
import com.nexaluvia.core.repository.PriceRepository;
import com.nexaluvia.core.repository.ProductImageRepository;
import com.nexaluvia.core.repository.ProductRepository;
import com.nexaluvia.core.repository.SkuRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

/** Batch reads inside a single read-only transaction, preserving search-result order. */
public class ProductReadService {
    private static final String PUBLISHED = "20";

    public record Image(String imageKey, String altText) {}
    public record Variant(String skuCode, String color, String size, int amount, Integer regularAmount,
            boolean available) {}
    public record Detail(long productId, String name, String description, int maxQty, boolean returnable,
            List<Image> images, List<Variant> skus) {}
    public record Summary(long productId, String name, int amount, boolean hasPriceRange,
            String imageKey, boolean available) {}

    private final ProductRepository products;
    private final ProductImageRepository images;
    private final SkuRepository skus;
    private final PriceRepository prices;
    private final InventoryRepository inventories;
    private final Clock clock;

    public ProductReadService(ProductRepository products, ProductImageRepository images, SkuRepository skus,
            PriceRepository prices, InventoryRepository inventories, Clock clock) {
        this.products = products;
        this.images = images;
        this.skus = skus;
        this.prices = prices;
        this.inventories = inventories;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Detail detail(long id) {
        return read(List.of(id), true).stream().map(ProductData::detail).findFirst().orElseThrow(() -> new BusinessException("E0004"));
    }

    @Transactional(readOnly = true)
    public List<Summary> summaries(List<Long> ids) {
        return read(ids, false).stream().filter(p -> !p.detail().skus().isEmpty())
                .map(ProductReadService::summarize).toList();
    }

    private record ProductData(Detail detail, boolean anyAvailable) {}

    private List<ProductData> read(List<Long> ids, boolean includeHistory) {
        if (ids.isEmpty()) return List.of();
        var found = products.findByProductIdInAndPublishCode(ids, PUBLISHED);
        if (found.isEmpty()) return List.of();
        var productIds = found.stream().map(Product::getProductId).toList();
        var allSkus = skus.findByProductIdInAndActiveTrueOrderBySkuIdAsc(productIds);
        var skuIds = allSkus.stream().map(Sku::getSkuId).toList();
        Instant now = clock.instant();
        List<Price> priceRows = skuIds.isEmpty() ? List.of() : includeHistory
                ? prices.findBySkuIdInAndStartAtLessThanEqualOrderByStartAtAscPriceIdAsc(skuIds, now)
                : prices.findCurrent(skuIds, now);
        var histories = priceRows.stream().collect(Collectors.groupingBy(Price::getSkuId));
        Map<Long, Inventory> stock = skuIds.isEmpty() ? Map.of()
                : inventories.findBySkuIdIn(skuIds).stream()
                        .collect(Collectors.toMap(Inventory::getSkuId, Function.identity()));
        var byProduct = allSkus.stream().collect(Collectors.groupingBy(Sku::getProductId));
        var imageMap = images.findByProductIdInOrderBySortNoAscImageIdAsc(productIds).stream()
                .collect(Collectors.groupingBy(ProductImage::getProductId));
        var productMap = found.stream().collect(Collectors.toMap(Product::getProductId, Function.identity()));
        return ids.stream().map(productMap::get).filter(Objects::nonNull).map(p -> {
            var activeSkus = byProduct.getOrDefault(p.getProductId(), List.of());
            var variants = activeSkus.stream()
                    .map(s -> variant(s, p.getPublishedAt(), histories.getOrDefault(s.getSkuId(), List.of()),
                            stock.get(s.getSkuId()), now))
                    .filter(Objects::nonNull).toList();
            var pictures = imageMap.getOrDefault(p.getProductId(), List.of()).stream()
                    .map(i -> new Image(i.getS3Key(), i.getAltText())).toList();
            boolean anyAvailable = activeSkus.stream().anyMatch(s -> available(stock.get(s.getSkuId())));
            return new ProductData(new Detail(p.getProductId(), p.getName(), p.getDescription(), p.getMaxQty(),
                    p.isReturnable(), pictures, variants), anyAvailable);
        }).toList();
    }

    private static Variant variant(Sku sku, Instant publishedAt, List<Price> history, Inventory inventory,
            Instant now) {
        var periods = history.stream().map(p -> new PriceDisplayPolicy.Period(
                p.getPriceCode(), p.getAmount(), p.getStartAt(), p.getEndAt())).toList();
        var price = PriceDisplayPolicy.effective(periods, publishedAt, now);
        if (price == null) return null;
        return new Variant(sku.getSkuCode(), sku.getColor(), sku.getSize(), price.amount(), price.regularAmount(),
                available(inventory));
    }

    private static boolean available(Inventory inventory) {
        return inventory != null && (long) inventory.getStockQty() - inventory.getAllocatedQty() >= 1;
    }

    private static Summary summarize(ProductData data) {
        Detail p = data.detail();
        int min = p.skus().stream().mapToInt(Variant::amount).min().orElseThrow();
        return new Summary(p.productId(), p.name(), min, p.skus().stream().anyMatch(s -> s.amount() != min),
                p.images().isEmpty() ? null : p.images().getFirst().imageKey(),
                data.anyAvailable());
    }
}
