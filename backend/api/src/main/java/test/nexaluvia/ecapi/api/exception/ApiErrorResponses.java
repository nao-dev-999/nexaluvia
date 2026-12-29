package test.nexaluvia.ecapi.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import test.nexaluvia.ecapi.api.exception.ApiErrorResponse.FieldViolation;

public final class ApiErrorResponses {

    private static final ResourceBundle MESSAGES =
            ResourceBundle.getBundle("api-errors", Locale.ROOT);

    private static final String ATTRIBUTE = ApiErrorResponses.class.getName() + ".code";

    private ApiErrorResponses() {}

    public static void recordCode(HttpServletRequest request, ApiErrorCode code) {
        request.setAttribute(ATTRIBUTE, code.code());
    }

    public static String recordedCode(HttpServletRequest request) {
        return request.getAttribute(ATTRIBUTE) instanceof String code ? code : null;
    }

    public static ApiErrorResponse create(
            ApiErrorCode error, String traceId, List<FieldViolation> fields) {
        return new ApiErrorResponse(
                error.code(),
                MESSAGES.getString(error.code()),
                traceId,
                error == ApiErrorCode.INVALID_REQUEST ? fields : List.of());
    }
}
