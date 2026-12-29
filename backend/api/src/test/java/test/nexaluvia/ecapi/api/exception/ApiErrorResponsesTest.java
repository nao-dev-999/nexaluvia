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
                .map(ApiErrorCode::status).toList());
        for (ApiErrorCode code : ApiErrorCode.values()) {
            ApiErrorResponse response = ApiErrorResponses.create(code, "a".repeat(32), List.of());
            assertEquals(code.code(), response.code());
            assertFalse(response.message().isBlank());
            assertTrue(response.fields().isEmpty());
        }
    }

    @Test
    void onlyInvalidRequestContainsFieldErrors() {
        List<FieldViolation> fields = List.of(new FieldViolation("id", "V-006"));
        assertEquals(fields, ApiErrorResponses.create(
                ApiErrorCode.INVALID_REQUEST, "a".repeat(32), fields).fields());
        assertTrue(ApiErrorResponses.create(
                ApiErrorCode.INTERNAL_ERROR, "a".repeat(32), fields).fields().isEmpty());
    }
}
