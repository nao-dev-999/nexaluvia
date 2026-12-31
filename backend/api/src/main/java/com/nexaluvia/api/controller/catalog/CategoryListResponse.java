package com.nexaluvia.api.controller.catalog;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexaluvia.api.service.catalog.CategoryView;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;
import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record CategoryListResponse(@Schema(requiredMode = REQUIRED) List<Item> items) {
    static CategoryListResponse from(List<CategoryView> views) {
        return new CategoryListResponse(views.stream().map(view -> new Item(view.categoryId(),
                view.parentId(), view.name(), view.sortNo(), view.active(), view.version())).toList());
    }

    @Schema(name = "CategoryItem")
    public record Item(@Schema(requiredMode = REQUIRED) long categoryId,
            @Schema(requiredMode = REQUIRED, nullable = true)
            @JsonInclude(JsonInclude.Include.ALWAYS) Long parentId,
            @Schema(requiredMode = REQUIRED, maxLength = 60) String name,
            @Schema(requiredMode = REQUIRED) int sortNo,
            @Schema(requiredMode = REQUIRED) @JsonProperty("isActive") boolean active,
            @Schema(requiredMode = REQUIRED) int version) {}
}
