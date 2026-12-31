package com.nexaluvia.api.service.catalog;

/** Category data exposed by the application service, independent of the HTTP layer. */
public record CategoryView(long categoryId, Long parentId, String name, int sortNo,
        boolean active, int version) {
}
