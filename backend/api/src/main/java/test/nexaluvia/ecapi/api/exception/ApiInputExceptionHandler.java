package test.nexaluvia.ecapi.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.core.exc.InputCoercionException;
import tools.jackson.core.JacksonException;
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
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import java.beans.PropertyEditorSupport;
import test.nexaluvia.ecapi.api.config.InputNormalizationConfiguration;
import test.nexaluvia.ecapi.api.validation.ValidationCode;
import test.nexaluvia.ecapi.api.validation.ValidationFieldErrors;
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
        String code = ValidationCode.forType(exception.getRequiredType());
        String name = exception.getName();
        List<FieldViolation> fields = code != null && ValidationFieldErrors.validName(name)
                ? List.of(new FieldViolation(name, code))
                : List.of();
        return response(request, ApiErrorCode.INVALID_REQUEST, fields);
    }

    @InitBinder
    public void normalizeInput(WebDataBinder binder) {
        binder.registerCustomEditor(String.class, new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                setValue(InputNormalizationConfiguration.normalize(text));
            }
        });
        binder.setDeclarativeBinding(true);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        try {
            return response(request, ApiErrorCode.INVALID_REQUEST, ValidationFieldErrors.collect(
                    exception.getParameter().getParameterType(), exception.getBindingResult().getAllErrors()));
        } catch (IllegalStateException ex) {
            // An undefined code or ambiguous IF ordering is a programming error, not client input.
            return response(request, ApiErrorCode.INTERNAL_ERROR, List.of());
        }
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingHeader(
            MissingRequestHeaderException exception, HttpServletRequest request) {
        // Header names may contain hyphens; they are declared by the controller, not supplied values.
        String name = exception.getHeaderName();
        return response(request, ApiErrorCode.INVALID_REQUEST,
                name.matches("[A-Za-z][A-Za-z0-9-]{0,99}")
                        ? List.of(new FieldViolation(name, "V0001")) : List.of());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException exception, HttpServletRequest request) {
        return missingField(request, exception.getParameterName());
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingPart(
            MissingServletRequestPartException exception, HttpServletRequest request) {
        return missingField(request, exception.getRequestPartName());
    }

    private ResponseEntity<ApiErrorResponse> missingField(HttpServletRequest request, String name) {
        return response(request, ApiErrorCode.INVALID_REQUEST, ValidationFieldErrors.validName(name)
                ? List.of(new FieldViolation(name, "V0001")) : List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedBody(
            HttpMessageNotReadableException exception, HttpServletRequest request) {
        for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof MismatchedInputException mismatch) {
                return bodyTypeError(request, mismatch, mismatch.getTargetType());
            }
            if (cause instanceof InputCoercionException coercion) {
                return bodyTypeError(request, coercion, coercion.getTargetType());
            }
        }
        return response(request, ApiErrorCode.INVALID_REQUEST, List.of());
    }

    private ResponseEntity<ApiErrorResponse> bodyTypeError(
            HttpServletRequest request, JacksonException exception, Class<?> type) {
        String code = ValidationCode.forType(type);
        StringBuilder name = new StringBuilder();
        for (var reference : exception.getPath()) {
            if (reference.getPropertyName() != null) {
                if (!name.isEmpty()) name.append('.');
                name.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                name.append('[').append(reference.getIndex()).append(']');
            }
        }
        return response(request, ApiErrorCode.INVALID_REQUEST,
                code != null && ValidationFieldErrors.validName(name.toString())
                        ? List.of(new FieldViolation(name.toString(), code)) : List.of());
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

}
