package test.nexaluvia.ecapi.api.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import test.nexaluvia.ecapi.api.exception.ApiErrorResponse.FieldViolation;

class ApiErrorResponsesTest {

    @Test
    void commonCodesHaveStatusAndNonEmptyMessage() {
        List<Integer> statuses = List.of(400, 401, 403, 404, 409, 429, 500, 503);
        assertEquals(statuses, java.util.Arrays.stream(ApiErrorCode.values())
                .limit(8).map(ApiErrorCode::status).toList());
        assertEquals(52, ApiErrorCode.values().length);
        for (ApiErrorCode code : ApiErrorCode.values()) {
            assertTrue(code.code().matches("E[0-9]{4}"));
            ApiErrorResponse response = ApiErrorResponses.create(code, "a".repeat(32), List.of());
            assertEquals(code.code(), response.code());
            assertFalse(response.message().isBlank());
            assertTrue(response.fields().isEmpty());
            assertEquals(code, ApiErrorCode.fromCode(code.code()).orElseThrow());
        }
    }

    @Test
    void messageCatalogContainsExactlyTheDefinedErrorCodes() {
        var keys = java.util.ResourceBundle.getBundle("api-errors", java.util.Locale.ROOT).keySet();
        var codes = java.util.Arrays.stream(ApiErrorCode.values())
                .map(ApiErrorCode::code).collect(java.util.stream.Collectors.toSet());
        assertEquals(codes, keys);
    }

    @Test
    void onlyInvalidRequestContainsFieldErrors() {
        List<FieldViolation> fields = List.of(new FieldViolation("id", "V0006"));
        assertEquals(fields, ApiErrorResponses.create(
                ApiErrorCode.INVALID_REQUEST, "a".repeat(32), fields).fields());
        assertTrue(ApiErrorResponses.create(
                ApiErrorCode.INTERNAL_ERROR, "a".repeat(32), fields).fields().isEmpty());
    }
}
