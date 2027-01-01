package com.nexaluvia.api.controller.catalog;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.nexaluvia.api.contract.OpenApiContractAssertions;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.security.ApiSecurityConfig;
import com.nexaluvia.api.security.ratelimit.RateLimitBackend;
import com.nexaluvia.api.service.catalog.ProductCatalogService;
import com.nexaluvia.core.client.search.ProductSearchCriteria;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.catalog.ProductReadService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

class ProductControllerTest {
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private StubService service;
    private OpenApiContractAssertions contract;
    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() throws Exception {
        contract = new OpenApiContractAssertions();
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().setActiveProfiles("database");
        ApiMessageTestSupport.configure(context);
        context.register(WebConfig.class);
        context.refresh();
        service = context.getBean(StubService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void close() { context.close(); }

    @Test
    void searchNormalizesKeywordsAndClampsPageWithSize() throws Exception {
        var result = mvc.perform(get("/v1/products").header("X-Client-Ip", "203.0.113.5")
                .param("keyword", "ＡＢＣ　白").param("size", "100").param("page", "999")
                .param("colors", "白", "紺").param("sort", "priceAsc").param("inStock", "true")).andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        contract.assertResponse("AP0001", result);
        assertEquals(100, service.criteria.page());
        assertEquals(100, service.criteria.size());
        assertEquals(List.of("ABC", "白"), service.criteria.keywords());
        assertEquals(List.of("白", "紺"), service.criteria.colors());
        assertTrue(service.criteria.inStock());
        assertEquals(ProductSearchCriteria.Sort.PRICE_ASC, service.criteria.sort());
    }

    @Test
    void searchCollectsInvalidFieldsAndMaxPriceComparison() throws Exception {
        var result = mvc.perform(get("/v1/products").header("X-Client-Ip", "203.0.113.5")
                .param("categoryId", "abc").param("priceMin", "2000").param("priceMax", "1000")
                .param("inStock", "yes").param("sort", "bogus").param("size", "101")).andReturn();
        assertEquals(400, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        contract.assertResponse("AP0001", result);
        assertEquals(mapper.readTree("""
                [{"name":"categoryId","code":"V0006"},{"name":"priceMax","code":"V0006"},
                 {"name":"inStock","code":"V0009"},{"name":"sort","code":"V0009"},{"name":"size","code":"V0006"}]
                """), mapper.readTree(result.getResponse().getContentAsString()).path("fields"));
        assertNull(service.criteria);
    }

    @Test
    void defaultPageAndEmptyResultsMatchContract() throws Exception {
        service.empty = true;
        var result = mvc.perform(get("/v1/products").header("X-Client-Ip", "203.0.113.5")).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        contract.assertResponse("AP0001", result);
        assertEquals(1, service.criteria.page());
        assertEquals(20, service.criteria.size());
        assertEquals(0, mapper.readTree(result.getResponse().getContentAsString()).path("items").size());
    }

    @Test
    void detailHasRequiredNullFieldsAndInvalidIdsAre404() throws Exception {
        var response = mvc.perform(get("/v1/products/42").header("X-Client-Ip", "203.0.113.5")).andReturn();
        assertEquals(200, response.getResponse().getStatus());
        contract.assertResponse("AP0002", response);
        for (String id : List.of("abc", "0", "-1", "99999999999999999999")) {
            var result = mvc.perform(get("/v1/products/" + id).header("X-Client-Ip", "203.0.113.5")).andReturn();
            assertEquals(404, result.getResponse().getStatus());
            contract.assertResponse("AP0002", result);
            assertEquals("E0004", mapper.readTree(result.getResponse().getContentAsString()).path("code").asString());
        }
    }

    @Test
    void searchUnavailableMatches503Contract() throws Exception {
        service.unavailable = true;
        var response = mvc.perform(get("/v1/products").header("X-Client-Ip", "203.0.113.5")
                .param("keyword", "shirt")).andReturn();
        assertEquals(503, response.getResponse().getStatus());
        contract.assertResponse("AP0001", response);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({ApiSecurityConfig.class, ApiInputExceptionHandler.class, ProductController.class})
    static class WebConfig {
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean @Primary RateLimitBackend testRateLimiter() { return (key, capacity) -> 0; }
        @Bean StubService productCatalogService() { return new StubService(); }
    }

    private static final class StubService extends ProductCatalogService {
        ProductSearchCriteria criteria;
        boolean empty;
        boolean unavailable;
        StubService() { super(null, null, null); }

        @Override public SearchResult search(ProductSearchCriteria criteria) {
            this.criteria = criteria;
            if (unavailable) throw new BusinessException("E0008");
            return new SearchResult(empty ? List.of() : List.of(new ProductReadService.Summary(
                    42L, "シャツ", 3300, false, null, true)), List.of("白"), List.of("M"), empty ? 0 : 1,
                    criteria.page());
        }

        @Override public ProductReadService.Detail detail(long id) {
            return new ProductReadService.Detail(id, "シャツ", null, 10, true,
                    List.of(new ProductReadService.Image("products/image.jpg", null)),
                    List.of(new ProductReadService.Variant("SKU", null, null, 3300, null, true)));
        }
    }
}
