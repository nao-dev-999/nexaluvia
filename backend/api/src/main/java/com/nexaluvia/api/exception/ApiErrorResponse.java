package com.nexaluvia.api.exception;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;
import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record ApiErrorResponse(@Schema(requiredMode = REQUIRED) String code,
        @Schema(requiredMode = REQUIRED) String message, @Schema(requiredMode = REQUIRED) String traceId,
        @Schema(requiredMode = REQUIRED) List<FieldViolation> fields) {

    public ApiErrorResponse {
        fields = List.copyOf(fields);
    }

    public record FieldViolation(@Schema(requiredMode = REQUIRED) String name, @Schema(requiredMode = REQUIRED) String code) {}
}
