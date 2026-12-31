package com.nexaluvia.api.controller.catalog;

import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.filter.ClientIpAddress;
import com.nexaluvia.core.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import com.nexaluvia.api.service.catalog.CategoryReadService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("database")
public class CategoryController {
    private final CategoryReadService service;

    public CategoryController(CategoryReadService service) {
        this.service = service;
    }

    @GetMapping("/v1/categories")
    public ResponseEntity<CategoryListResponse> findCategories(Authentication authentication, HttpServletRequest request) {
        var clientIps = Collections.list(request.getHeaders("X-Client-Ip"));
        if (clientIps.size() != 1 || ClientIpAddress.parse(clientIps.getFirst()) == null) {
            throw new BusinessException("E0007");
        }
        boolean administrator = authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof SessionPrincipal principal
                && principal.administrator();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore())
                .body(CategoryListResponse.from(service.findCategories(administrator)));
    }
}
