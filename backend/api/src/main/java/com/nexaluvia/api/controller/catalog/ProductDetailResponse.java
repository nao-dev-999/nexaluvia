package com.nexaluvia.api.controller.catalog;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexaluvia.core.service.catalog.ProductReadService;
import java.util.List;

public record ProductDetailResponse(long productId, String name,
        @JsonInclude(JsonInclude.Include.ALWAYS) String description, int maxQty,
        @JsonProperty("isReturnable") boolean returnable, List<Image> images, List<Variant> skus) {
    static ProductDetailResponse from(ProductReadService.Detail detail) {
        return new ProductDetailResponse(detail.productId(), detail.name(), detail.description(), detail.maxQty(),
                detail.returnable(), detail.images().stream().map(i -> new Image(i.imageKey(), i.altText())).toList(),
                detail.skus().stream().map(s -> new Variant(s.skuCode(), s.color(), s.size(), s.amount(),
                        s.regularAmount(), s.available())).toList());
    }

    public record Image(String imageKey, @JsonInclude(JsonInclude.Include.ALWAYS) String altText) {}
    public record Variant(String skuCode,
            @JsonInclude(JsonInclude.Include.ALWAYS) String color,
            @JsonInclude(JsonInclude.Include.ALWAYS) String size,
            int amount, @JsonInclude(JsonInclude.Include.ALWAYS) Integer regularAmount, boolean available) {}
}
