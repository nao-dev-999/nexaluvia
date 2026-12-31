package com.nexaluvia.api.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexaluvia.api.service.catalog.CategoryReadService;
import com.nexaluvia.api.service.catalog.CategoryView;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Generates the contract in a mock servlet context; no documentation endpoint is shipped. */
@SpringBootTest(classes = OpenApiContractTest.ContractConfiguration.class, properties = {
    "springdoc.api-docs.version=OPENAPI_3_0",
    "springdoc.writer-with-order-by-keys=true",
    "springdoc.override-with-generic-response=false",
    "springdoc.paths-to-match=/v1/**"
})
@ActiveProfiles("database")
class OpenApiContractTest {
    private static final Path CONTRACT = Path.of("../openapi/openapi.json");
    @Autowired WebApplicationContext context;

    @Test
    void generatedContractMatchesVersionedFile() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).build();
        var result = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        var mapper = JsonMapper.builder().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
        var document = mapper.readValue(result.getResponse().getContentAsString(), Map.class);
        document.remove("servers"); // Host is deployment-specific, not part of the contract.
        var generated = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n";
        var tree = mapper.readTree(generated);
        var operation = tree.path("paths").path("/v1/categories").path("get");
        assertEquals("AP0003", operation.path("operationId").asString());
        var item = tree.path("components").path("schemas").path("CategoryItem");
        assertTrue(item.path("properties").path("parentId").path("nullable").asBoolean());
        assertTrue(item.path("properties").has("isActive"));
        assertEquals(6, item.path("required").size());
        if (Boolean.getBoolean("nexaluvia.writeOpenApi")) {
            Files.createDirectories(CONTRACT.getParent());
            Files.writeString(CONTRACT, generated);
        } else {
            assertEquals(Files.readString(CONTRACT), generated,
                    "Run :api:test --tests '*OpenApiContractTest' -PwriteOpenApi to regenerate");
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {"org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration"})
    @ComponentScan(basePackages = "com.nexaluvia.api.controller", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = RestController.class))
    static class ContractConfiguration {
        @Bean OpenAPI openAPI() {
            return new OpenAPI().info(new Info().title("Nexaluvia API").version("v1"));
        }

        @Bean CategoryReadService categoryReadService() {
            return new CategoryReadService(null, null) {
                @Override public List<CategoryView> findCategories(boolean administrator) {
                    throw new AssertionError("Contract generation must not invoke business processing");
                }
            };
        }
    }
}
