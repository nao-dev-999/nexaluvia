package com.nexaluvia.api.controller.catalog;

import com.nexaluvia.api.exception.ApiErrorResponse;
import com.nexaluvia.api.security.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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

    @Operation(operationId = "AP0003", summary = "カテゴリ取得", parameters = {
        @Parameter(name = "X-Client-Ip", in = ParameterIn.HEADER, required = true,
                schema = @Schema(type = "string", maxLength = 45)),
        @Parameter(name = "X-Trace-Id", in = ParameterIn.HEADER,
                schema = @Schema(type = "string", maxLength = 32)),
        @Parameter(name = "sessionId", in = ParameterIn.COOKIE,
                schema = @Schema(type = "string", maxLength = 64)),
        @Parameter(name = "adminSessionId", in = ParameterIn.COOKIE,
                schema = @Schema(type = "string", maxLength = 64))
    })
    @ApiResponse(responseCode = "200", description = "カテゴリ一覧", headers = {
        @Header(name = "X-Trace-Id", required = true, schema = @Schema(type = "string")),
        @Header(name = "Cache-Control", required = true, schema = @Schema(type = "string", example = "no-store"))
    }, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryListResponse.class)))
    @ApiResponse(responseCode = "429", description = "E0006", headers = {
        @Header(name = "Retry-After", required = true, schema = @Schema(type = "integer")),
        @Header(name = "X-Trace-Id", required = true, schema = @Schema(type = "string")),
        @Header(name = "Cache-Control", required = true, schema = @Schema(type = "string", example = "no-store"))
    }, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "500", description = "E0007", headers = {
        @Header(name = "X-Trace-Id", required = true, schema = @Schema(type = "string")),
        @Header(name = "Cache-Control", required = true, schema = @Schema(type = "string", example = "no-store"))
    }, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "E0008", headers = {
        @Header(name = "X-Trace-Id", required = true, schema = @Schema(type = "string")),
        @Header(name = "Cache-Control", required = true, schema = @Schema(type = "string", example = "no-store")),
        @Header(name = "Retry-After", description = "メンテナンス時", schema = @Schema(type = "integer"))
    }, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping("/v1/categories")
    public ResponseEntity<CategoryListResponse> findCategories(@Parameter(hidden = true) Authentication authentication) {
        boolean administrator = authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof SessionPrincipal principal
                && principal.administrator();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .cacheControl(CacheControl.noStore())
                .body(CategoryListResponse.from(service.findCategories(administrator)));
    }
}
