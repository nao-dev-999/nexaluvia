package com.nexaluvia.api.controller.catalog;

import com.nexaluvia.api.service.catalog.ProductCatalogService;
import com.nexaluvia.core.exception.BusinessException;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("database")
public class ProductController {
    private final ProductCatalogService service;

    public ProductController(ProductCatalogService service) {
        this.service = service;
    }

    @GetMapping("/v1/products")
    public ResponseEntity<ProductSearchResponse> search(@Valid @ModelAttribute ProductSearchRequest request,
            BindingResult errors) {
        return ok(ProductSearchResponse.from(service.search(request.criteria(errors))));
    }

    @GetMapping("/v1/products/{id}")
    public ResponseEntity<ProductDetailResponse> detail(@PathVariable("id") String id) {
        return ok(ProductDetailResponse.from(service.detail(productId(id))));
    }

    private static long productId(String id) {
        try {
            if (id != null && id.matches("[0-9]+")) {
                long value = Long.parseLong(id);
                if (value > 0) return value;
            }
        } catch (NumberFormatException invalid) {
            // The individual AP0002 contract returns 404 for invalid identifiers.
        }
        throw new BusinessException("E0004");
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore()).body(body);
    }
}
