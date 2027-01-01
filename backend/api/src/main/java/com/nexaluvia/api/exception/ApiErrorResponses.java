package com.nexaluvia.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import com.nexaluvia.api.exception.ApiErrorResponse.FieldViolation;

@Component
public final class ApiErrorResponses {

    private final MessageSource messageSource;

    private static final String ATTRIBUTE = ApiErrorResponses.class.getName() + ".code";

    public ApiErrorResponses(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    public static void recordCode(HttpServletRequest request, ApiErrorCode code) {
        request.setAttribute(ATTRIBUTE, code.code());
    }

    public static String recordedCode(HttpServletRequest request) {
        return request.getAttribute(ATTRIBUTE) instanceof String code ? code : null;
    }

    public ApiErrorResponse create(
            ApiErrorCode error, String traceId, List<FieldViolation> fields) {
        return new ApiErrorResponse(
                error.code(),
                messageSource.getMessage(error.code(), null, Locale.ROOT),
                traceId,
                error == ApiErrorCode.INVALID_REQUEST ? fields : List.of());
    }
}
