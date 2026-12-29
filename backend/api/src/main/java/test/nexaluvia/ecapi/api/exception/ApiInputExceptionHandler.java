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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.servlet.NoHandlerFoundException;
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
        return response(request, ApiErrorCode.INVALID_REQUEST, fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedBody(HttpServletRequest request) {
        return response(request, ApiErrorCode.INVALID_REQUEST, List.of());
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class, HttpRequestMethodNotSupportedException.class})
    public ResponseEntity<ApiErrorResponse> handleNotFound(HttpServletRequest request) {
        return response(request, ApiErrorCode.NOT_FOUND, List.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(HttpServletRequest request) {
        return response(request, ApiErrorCode.FORBIDDEN, List.of());
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpServletRequest request, ApiErrorCode code, List<FieldViolation> fields) {
        String traceId = RequestTracingFilter.resolveTraceId(request);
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
            return "V0006";
        }
        if (type == LocalDate.class || type == LocalDateTime.class || type == OffsetDateTime.class) {
            return "V0013";
        }
        if (type.isEnum() || type == boolean.class || type == Boolean.class) {
            return "V0009";
        }
        return null;
    }
}
