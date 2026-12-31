package com.nexaluvia.api.contract;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Test-only assertions for the OpenAPI schema constructs used by AP0003. */
public final class OpenApiContractAssertions {
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private final JsonNode document;

    public OpenApiContractAssertions() throws IOException {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (var input = Files.newInputStream(Path.of("../openapi/openapi.yaml"))) {
            document = MAPPER.valueToTree(new Yaml(new SafeConstructor(options)).load(input));
        }
    }

    public void assertResponse(String operationId, MvcResult result) throws IOException {
        var request = result.getRequest();
        var pattern = request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path = pattern == null ? request.getRequestURI() : pattern.toString();
        var operation = document.path("paths").path(path)
                .path(request.getMethod().toLowerCase(Locale.ROOT));
        assertEquals(operationId, operation.path("operationId").asString(), "OpenAPI operation");
        var response = result.getResponse();
        var contract = operation.path("responses").path(Integer.toString(response.getStatus()));
        assertTrue(contract.isObject(), "Undocumented response status: " + response.getStatus());
        var mediaType = MediaType.parseMediaType(response.getContentType());
        var schema = contract.path("content").path(mediaType.getType() + "/" + mediaType.getSubtype())
                .path("schema");
        assertSchema(schema, MAPPER.readTree(response.getContentAsString()), "$");
        for (var header : contract.path("headers").properties()) {
            String name = header.getKey();
            var definition = header.getValue();
            String value = response.getHeader(name);
            if (definition.path("required").asBoolean()) assertNotNull(value, name);
            if (value != null) {
                var headerSchema = definition.path("schema");
                JsonNode actual = "integer".equals(headerSchema.path("type").asString())
                        ? MAPPER.readTree(value) : MAPPER.valueToTree(value);
                assertSchema(headerSchema, actual, name);
            }
        }
    }

    private void assertSchema(JsonNode schema, JsonNode value, String path) {
        assertTrue(schema.isObject(), "Missing schema: " + path);
        if (schema.has("$ref")) {
            String ref = schema.path("$ref").asString();
            assertTrue(ref.startsWith("#/components/schemas/"), "Unsupported schema reference: " + ref);
            assertSchema(document.at(ref.substring(1)), value, path);
            return;
        }
        if (value.isNull()) {
            assertTrue(schema.path("nullable").asBoolean(), "Unexpected null: " + path);
            return;
        }
        switch (schema.path("type").asString()) {
            case "object" -> assertObject(schema, value, path);
            case "array" -> {
                assertTrue(value.isArray(), path);
                if (schema.has("maxItems")) assertTrue(value.size() <= schema.path("maxItems").asInt(), path);
                for (var item : value) assertSchema(schema.path("items"), item, path + "[]");
            }
            case "string" -> {
                assertTrue(value.isString(), path);
                if (schema.has("maxLength")) {
                    String text = value.asString();
                    assertTrue(text.codePointCount(0, text.length()) <= schema.path("maxLength").asInt(), path);
                }
            }
            case "integer" -> assertInteger(schema, value, path);
            case "boolean" -> assertTrue(value.isBoolean(), path);
            default -> fail("Unsupported schema type: " + path);
        }
    }

    private void assertObject(JsonNode schema, JsonNode value, String path) {
        assertTrue(value.isObject(), path);
        for (var required : schema.path("required")) {
            assertTrue(value.has(required.asString()), path + "." + required.asString());
        }
        for (var field : value.properties()) {
            // Reject undocumented response fields, even though OpenAPI permits additional properties by default.
            assertSchema(schema.path("properties").path(field.getKey()), field.getValue(),
                    path + "." + field.getKey());
        }
    }

    private void assertInteger(JsonNode schema, JsonNode value, String path) {
        assertTrue(value.isIntegralNumber(), path);
        if (schema.has("minimum")) assertTrue(value.asLong() >= schema.path("minimum").asLong(), path);
        if (schema.has("maximum")) assertTrue(value.asLong() <= schema.path("maximum").asLong(), path);
        switch (schema.path("format").asString()) {
            case "int32" -> assertTrue(value.canConvertToInt(), path);
            case "int64" -> assertTrue(value.canConvertToLong(), path);
            default -> { }
        }
    }
}
