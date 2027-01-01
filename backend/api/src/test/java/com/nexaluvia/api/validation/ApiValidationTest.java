package com.nexaluvia.api.validation;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.nexaluvia.api.config.InputNormalizationConfiguration;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.filter.RequestTracingFilter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

public class ApiValidationTest {
    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(InputNormalizationConfiguration.inputNormalizationModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new FixtureController())
            .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
            .setMessageConverters(new JacksonJsonHttpMessageConverter(mapper))
            .addFilters(new RequestTracingFilter())
            .build();

    @Test
    void aggregatesFieldsInRecordOrderAndKeepsFirstDefinedError() throws Exception {
        var response = mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"zeta":" abcd ","alpha":"   ","items":[{"name":""},{"name":"toolong"}]}
                        """)).andReturn().getResponse();
        assertEquals(400, response.getStatus(), response.getContentAsString());
        var error = mapper.readTree(response.getContentAsString());
        assertEquals("E0001", error.get("code").asText());
        var fields = error.get("fields");
        assertEquals(4, fields.size(), response.getContentAsString());
        assertEquals("zeta", fields.get(0).get("name").asText());
        assertEquals("V0002", fields.get(0).get("code").asText());
        assertEquals("alpha", fields.get(1).get("name").asText());
        assertEquals("V0001", fields.get(1).get("code").asText());
        assertEquals("items[0].name", fields.get(2).get("name").asText());
        assertEquals("items[1].name", fields.get(3).get("name").asText());
        assertFalse(response.getContentAsString().contains("abcd"));
    }

    @Test
    void normalizesJsonAndIgnoresUnknownFields() throws Exception {
        var response = mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"zeta":" AB ","alpha":" hello ","items":[],"futureField":"ignored"}
                        """)).andReturn().getResponse();
        assertEquals(200, response.getStatus(), response.getContentAsString());
        var result = mapper.readTree(response.getContentAsString());
        assertEquals("AB", result.get("zeta").asText());
        assertEquals("hello", result.get("alpha").asText());
    }

    @Test
    void queryStringsAreNormalizedBeforeValidation() throws Exception {
        var response = mvc.perform(get("/query").param("keyword", "  ")).andReturn().getResponse();
        assertEquals(400, response.getStatus(), response.getContentAsString());
        assertEquals("V0001", mapper.readTree(response.getContentAsString())
                .get("fields").get(0).get("code").asText());
        var valid = mvc.perform(get("/query").param("keyword", " abc ")).andReturn().getResponse();
        assertEquals(200, valid.getStatus(), valid.getContentAsString());
        assertEquals("abc", mapper.readTree(valid.getContentAsString()).get("keyword").asText());
    }

    @Test
    void rejectsNumericStringAndFractionWithNumericFieldCode() throws Exception {
        for (String json : List.of("{\"quantity\":\"3\"}", "{\"quantity\":3.5}")) {
            var response = mvc.perform(post("/number").contentType(MediaType.APPLICATION_JSON)
                    .content(json)).andReturn().getResponse();
            assertEquals(400, response.getStatus(), response.getContentAsString());
            var field = mapper.readTree(response.getContentAsString()).get("fields").get(0);
            assertEquals("quantity", field.get("name").asText());
            assertEquals("V0006", field.get("code").asText());
        }
    }

    @Test
    void dateTextAndCrossFieldErrorsAreMappedToCorrectField() throws Exception {
        var invalid = mvc.perform(post("/period").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"start":"2027-02-30","end":"2027-01-01"}
                        """)).andReturn().getResponse();
        assertEquals(400, invalid.getStatus(), invalid.getContentAsString());
        var fields = mapper.readTree(invalid.getContentAsString()).get("fields");
        assertEquals(1, fields.size());
        assertEquals("V0013", fields.get(0).get("code").asText());
        var reversed = mvc.perform(post("/period").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"start":"2027-02-01","end":"2027-01-01"}
                        """)).andReturn().getResponse();
        assertEquals(400, reversed.getStatus(), reversed.getContentAsString());
        var field = mapper.readTree(reversed.getContentAsString()).get("fields").get(0);
        assertEquals("end", field.get("name").asText());
        assertEquals("V0008", field.get("code").asText());
    }

    @RestController
    public static class FixtureController {
        @PostMapping("/validate")
        public Request validate(@Valid @RequestBody Request request) { return request; }

        @GetMapping("/query")
        public Query query(@Valid @ModelAttribute Query query) { return query; }

        @PostMapping("/number")
        public Numeric numeric(@Valid @RequestBody Numeric numeric) { return numeric; }

        @PostMapping("/period")
        public Period period(@Valid @RequestBody Period period) { return period; }
    }

    public record Request(
            @ValidationOrder({"V0002", "V0009"})
            @Size(max = 2, message = "V0002") @Pattern(regexp = "[A-Z]+", message = "V0009") String zeta,
            @NotBlank(message = "V0001") @Size(max = 20, message = "V0002") String alpha,
            @Size(max = 10, message = "V0014") List<@Valid Item> items) {}

    public record Item(@NotBlank(message = "V0001") @Size(max = 5, message = "V0002") String name) {}

    public record Numeric(Integer quantity) {}

    public record Query(@NotBlank(message = "V0001") @Size(max = 10, message = "V0002") String keyword) {}

    @Chronological(start = "start", end = "end", dateTime = false)
    public record Period(@DateText String start, @DateText String end) {}
}
