package com.nexaluvia.api.controller.catalog;

import com.nexaluvia.api.config.InputNormalizationConfiguration;
import com.nexaluvia.api.exception.ApiValidationException;
import com.nexaluvia.api.validation.ValidationFieldErrors;
import com.nexaluvia.api.validation.ValidationOrder;
import com.nexaluvia.core.client.search.ProductSearchCriteria;
import com.nexaluvia.core.client.search.ProductSearchCriteria.Sort;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

record ProductSearchRequest(
        @Size(max = 100, message = "V0002") String keyword,
        String categoryId, String priceMin, String priceMax,
        @Size(max = 20, message = "V0014") @ValidationOrder({"V0014", "V0002"})
        List<@Size(max = 40, message = "V0002") String> colors,
        @Size(max = 20, message = "V0014") @ValidationOrder({"V0014", "V0002"})
        List<@Size(max = 40, message = "V0002") String> sizes,
        @Pattern(regexp = "true|false", message = "V0009") String inStock,
        @Pattern(regexp = "recommend|new|priceAsc|priceDesc", message = "V0009") String sort,
        String page, String size) {

    ProductSearchCriteria criteria(BindingResult errors) {
        Long category = number(categoryId, 1, Long.MAX_VALUE, "categoryId", errors);
        Long min = number(priceMin, 0, 9_999_999, "priceMin", errors);
        Long max = number(priceMax, 0, 9_999_999, "priceMax", errors);
        Long requestedPage = number(page, 1, Long.MAX_VALUE, "page", errors);
        Long requestedSize = number(size, 1, 100, "size", errors);
        if (min != null && max != null && max < min) reject(errors, "priceMax");
        if (errors.hasErrors()) {
            throw new ApiValidationException(ValidationFieldErrors.collect(ProductSearchRequest.class,
                    errors.getAllErrors()));
        }
        int pageSize = requestedSize == null ? 20 : requestedSize.intValue();
        int maxPage = Math.min(500, 10_000 / pageSize);
        int effectivePage = requestedPage == null ? 1 : (int) Math.min(requestedPage, maxPage);
        return new ProductSearchCriteria(words(keyword), category,
                min == null ? null : min.intValue(), max == null ? null : max.intValue(),
                options(colors), options(sizes), "true".equals(inStock), sortOf(sort), effectivePage, pageSize);
    }

    private static Long number(String raw, long min, long max, String field, BindingResult errors) {
        raw = InputNormalizationConfiguration.normalize(raw);
        if (raw == null) return null;
        try {
            if (raw.matches("[0-9]+")) {
                long value = Long.parseLong(raw);
                if (value >= min && value <= max) return value;
            }
        } catch (NumberFormatException invalid) {
            // Reject values beyond long's range using the same field code.
        }
        reject(errors, field);
        return null;
    }

    private static void reject(BindingResult errors, String field) {
        errors.addError(new FieldError(errors.getObjectName(), field, null, false, null, null, "V0006"));
    }

    private static Sort sortOf(String value) {
        if (value == null) return Sort.RECOMMEND;
        return switch (value) {
            case "new" -> Sort.NEW;
            case "priceAsc" -> Sort.PRICE_ASC;
            case "priceDesc" -> Sort.PRICE_DESC;
            default -> Sort.RECOMMEND;
        };
    }

    private static List<String> options(List<String> values) {
        if (values == null) return List.of();
        return values.stream().map(InputNormalizationConfiguration::normalize)
                .filter(Objects::nonNull).distinct().toList();
    }

    private static List<String> words(String keyword) {
        keyword = InputNormalizationConfiguration.normalize(keyword);
        if (keyword == null) return List.of();
        StringBuilder normalized = new StringBuilder();
        keyword.codePoints().forEach(cp -> normalized.appendCodePoint(
                cp >= 0xFF10 && cp <= 0xFF19 || cp >= 0xFF21 && cp <= 0xFF3A
                        || cp >= 0xFF41 && cp <= 0xFF5A ? cp - 0xFEE0 : cp));
        return Arrays.stream(normalized.toString().split("(?U)\\s+")).filter(s -> !s.isEmpty()).toList();
    }
}
