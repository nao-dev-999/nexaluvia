package test.nexaluvia.ecapi.api.exception;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import test.nexaluvia.ecapi.api.exception.ApiErrorResponse.FieldViolation;

public final class ApiErrorResponses {

    private static final ResourceBundle MESSAGES =
            ResourceBundle.getBundle("api-errors", Locale.ROOT);

    private ApiErrorResponses() {}

    public static ApiErrorResponse create(
            ApiErrorCode error, String traceId, List<FieldViolation> fields) {
        return new ApiErrorResponse(
                error.code(),
                MESSAGES.getString(error.code()),
                traceId,
                error == ApiErrorCode.INVALID_REQUEST ? fields : List.of());
    }
}
