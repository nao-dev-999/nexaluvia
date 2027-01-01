package com.nexaluvia.api.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Locale;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.NoSuchMessageException;
import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import org.junit.jupiter.api.Test;
import com.nexaluvia.api.exception.ApiErrorResponse.FieldViolation;

class ApiErrorResponsesTest {

    private final ApiErrorResponses responses = ApiMessageTestSupport.responses();

    @Test
    void commonCodesHaveStatusAndNonEmptyMessage() {
        List<Integer> statuses = List.of(400, 401, 403, 404, 409, 429, 500, 503);
        assertEquals(statuses, java.util.Arrays.stream(ApiErrorCode.values())
                .limit(8).map(ApiErrorCode::status).toList());
        assertEquals(52, ApiErrorCode.values().length);
        for (ApiErrorCode code : ApiErrorCode.values()) {
            assertTrue(code.code().matches("E[0-9]{4}"));
            ApiErrorResponse response = responses.create(code, "a".repeat(32), List.of());
            assertEquals(code.code(), response.code());
            assertFalse(response.message().isBlank());
            assertTrue(response.fields().isEmpty());
            assertEquals(code, ApiErrorCode.fromCode(code.code()).orElseThrow());
        }
    }

    @Test
    void messageCatalogContainsExactlyTheDefinedErrorCodes() {
        var keys = java.util.ResourceBundle.getBundle("api-errors", Locale.ROOT).keySet();
        var codes = java.util.Arrays.stream(ApiErrorCode.values())
                .map(ApiErrorCode::code).collect(java.util.stream.Collectors.toSet());
        assertEquals(codes, keys);
    }

    @Test
    void bootMessageSourceResolvesEveryExistingMessageWithoutChangingText() throws Exception {
        var expected = new Properties();
        try (var reader = new InputStreamReader(
                getClass().getResourceAsStream("/api-errors.properties"), StandardCharsets.UTF_8)) {
            expected.load(reader);
        }
        try (var context = new AnnotationConfigApplicationContext()) {
            new ConfigDataApplicationContextInitializer().initialize(context);
            context.register(MessageSourceAutoConfiguration.class, ApiErrorResponses.class);
            context.refresh();
            var bean = context.getBean(ApiErrorResponses.class);
            assertEquals("api-errors", context.getEnvironment().getProperty("spring.messages.basename"));
            assertEquals("UTF-8", context.getEnvironment().getProperty("spring.messages.encoding"));
            assertEquals("false", context.getEnvironment().getProperty("spring.messages.fallback-to-system-locale"));
            for (var code : ApiErrorCode.values()) {
                assertEquals(expected.getProperty(code.code()),
                        bean.create(code, "a".repeat(32), List.of()).message());
            }
            assertThrows(NoSuchMessageException.class, () -> context.getMessage("E9999", null, Locale.ROOT));
        }
    }

    @Test
    void onlyInvalidRequestContainsFieldErrors() {
        List<FieldViolation> fields = List.of(new FieldViolation("id", "V0006"));
        assertEquals(fields, responses.create(
                ApiErrorCode.INVALID_REQUEST, "a".repeat(32), fields).fields());
        assertTrue(responses.create(
                ApiErrorCode.INTERNAL_ERROR, "a".repeat(32), fields).fields().isEmpty());
    }
}
