package test.nexaluvia.ecapi.api.exception;

import java.util.List;

public record ApiErrorResponse(String code, String message, String traceId, List<FieldViolation> fields) {

    public ApiErrorResponse {
        fields = List.copyOf(fields);
    }

    public record FieldViolation(String name, String code) {}
}
