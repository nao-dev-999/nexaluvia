package com.nexaluvia.api.exception;

import java.util.List;

/** Aggregated field errors from checks that need values from multiple request fields. */
public final class ApiValidationException extends RuntimeException {
    private final List<ApiErrorResponse.FieldViolation> fields;

    public ApiValidationException(List<ApiErrorResponse.FieldViolation> fields) {
        super("Invalid API request");
        this.fields = List.copyOf(fields);
    }

    public List<ApiErrorResponse.FieldViolation> fields() {
        return fields;
    }
}
