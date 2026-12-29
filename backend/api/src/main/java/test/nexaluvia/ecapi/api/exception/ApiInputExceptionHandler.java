package test.nexaluvia.ecapi.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.core.exc.InputCoercionException;
import tools.jackson.core.JacksonException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import test.nexaluvia.ecapi.core.exception.BusinessException;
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

/** Common MVC error mapping; security filters use the same response catalog. */
@RestControllerAdvice
public class ApiInputExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApiInputExceptionHandler.class);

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
        } catch (RuntimeException ex) {
            // An undefined code or ambiguous IF ordering is a programming error, not client input.
            return serverError(request, ApiErrorCode.INTERNAL_ERROR, ex);
        }
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodValidation(
            HandlerMethodValidationException exception, HttpServletRequest request) {
        if (exception.isForReturnValue()) return serverError(request, ApiErrorCode.INTERNAL_ERROR, exception);
        try {
            var fields = new java.util.LinkedHashMap<String, FieldViolation>();
            for (var result : exception.getParameterValidationResults()) {
                var parameter = result.getMethodParameter();
                if (result instanceof ParameterErrors errors) {
                    for (var field : ValidationFieldErrors.collect(parameter.getParameterType(), errors.getAllErrors())) {
                        fields.putIfAbsent(field.name(), field);
                    }
                } else {
                    String name = parameter.getParameterName();
                    var header = parameter.getParameterAnnotation(RequestHeader.class);
                    var path = parameter.getParameterAnnotation(PathVariable.class);
                    var query = parameter.getParameterAnnotation(RequestParam.class);
                    if (header != null) name = !header.name().isEmpty() ? header.name() : header.value();
                    if (path != null) name = !path.name().isEmpty() ? path.name() : path.value();
                    if (query != null) name = !query.name().isEmpty() ? query.name() : query.value();
                    var codes = result.getResolvableErrors().stream()
                            .map(error -> error.getDefaultMessage()).distinct().toList();
                    if (codes.size() != 1 || !ValidationCode.contains(codes.getFirst())) {
                        throw new IllegalStateException("Direct method check must define a single validation code");
                    }
                    if (ValidationFieldErrors.validName(name)
                            || (header != null && name != null && name.matches("[A-Za-z][A-Za-z0-9-]{0,99}"))) {
                        fields.putIfAbsent(name, new FieldViolation(name, codes.getFirst()));
                    }
                }
            }
            return response(request, ApiErrorCode.INVALID_REQUEST, List.copyOf(fields.values()));
        } catch (RuntimeException ex) {
            return serverError(request, ApiErrorCode.INTERNAL_ERROR, ex);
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

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleBodyTooLarge(HttpServletRequest request) {
        return response(request, ApiErrorCode.INVALID_REQUEST, List.of());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthenticationFailure(HttpServletRequest request) {
        return response(request, ApiErrorCode.UNAUTHENTICATED, List.of());
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiErrorResponse> handleBusiness(BusinessException exception, HttpServletRequest request) {
        ApiErrorCode code = ApiErrorCode.fromCode(exception.code()).orElse(ApiErrorCode.INTERNAL_ERROR);
        return code.status() >= 500 ? serverError(request, code, exception)
                : response(request, code, List.of());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleOptimisticLock(HttpServletRequest request) {
        return response(request, ApiErrorCode.CONFLICT, List.of());
    }

    @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class,
            DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    public ResponseEntity<ApiErrorResponse> handleDatabaseUnavailable(Exception exception, HttpServletRequest request) {
        return serverError(request, ApiErrorCode.UNAVAILABLE, exception);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleUnknownConstraint(
            DataIntegrityViolationException exception, HttpServletRequest request) {
        // A service must translate a known constraint to its documented business error.
        return serverError(request, ApiErrorCode.INTERNAL_ERROR, exception);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception, HttpServletRequest request) {
        return serverError(request, ApiErrorCode.INTERNAL_ERROR, exception);
    }

    private ResponseEntity<ApiErrorResponse> serverError(
            HttpServletRequest request, ApiErrorCode code, Exception exception) {
        // Keep the stack frames for diagnostics without logging untrusted messages or causes:
        // JDBC/validation messages can contain SQL, request values or credentials.
        var sanitized = new IllegalStateException(exception.getClass().getName());
        sanitized.setStackTrace(exception.getStackTrace());
        LOGGER.error("API error {} traceId={}", code.code(), RequestTracingFilter.resolveTraceId(request), sanitized);
        return response(request, code, List.of());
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
