package test.nexaluvia.ecapi.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import test.nexaluvia.ecapi.api.exception.ApiErrorResponse.FieldViolation;
import test.nexaluvia.ecapi.api.filter.RequestTracingFilter;

/** Initial MVC exception mapping; authentication and filter errors are handled separately. */
@RestControllerAdvice
public class ApiInputExceptionHandler {

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        String code = validationCode(exception.getRequiredType());
        String name = exception.getName();
        List<FieldViolation> fields = code != null && name != null && name.length() <= 100
                ? List.of(new FieldViolation(name, code))
                : List.of();
        return invalidRequest(request, fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedBody(HttpServletRequest request) {
        return invalidRequest(request, List.of());
    }

    private ResponseEntity<ApiErrorResponse> invalidRequest(
            HttpServletRequest request, List<FieldViolation> fields) {
        String traceId = RequestTracingFilter.resolveTraceId(request);
        ApiErrorCode code = ApiErrorCode.INVALID_REQUEST;
        return ResponseEntity.status(code.status())
                .contentType(MediaType.parseMediaType("application/json; charset=utf-8"))
                .header(RequestTracingFilter.HEADER, traceId)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiErrorResponses.create(code, traceId, fields));
    }

    private static String validationCode(Class<?> type) {
        if (type == null) {
            return null;
        }
        if (Number.class.isAssignableFrom(type)
                || type == byte.class || type == short.class || type == int.class
                || type == long.class || type == float.class || type == double.class) {
            return "V-006";
        }
        if (type == LocalDate.class || type == LocalDateTime.class || type == OffsetDateTime.class) {
            return "V-013";
        }
        if (type.isEnum() || type == boolean.class || type == Boolean.class) {
            return "V-009";
        }
        return null;
    }
}
