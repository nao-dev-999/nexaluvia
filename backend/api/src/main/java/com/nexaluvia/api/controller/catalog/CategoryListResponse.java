package com.nexaluvia.api.controller.catalog;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexaluvia.api.service.catalog.CategoryView;
import java.util.List;

public record CategoryListResponse(List<Item> items) {
    static CategoryListResponse from(List<CategoryView> views) {
        return new CategoryListResponse(views.stream().map(view -> new Item(view.categoryId(),
                view.parentId(), view.name(), view.sortNo(), view.active(), view.version())).toList());
    }

    public record Item(long categoryId,
            @JsonInclude(JsonInclude.Include.ALWAYS) Long parentId,
            String name, int sortNo, @JsonProperty("isActive") boolean active, int version) {}
}
