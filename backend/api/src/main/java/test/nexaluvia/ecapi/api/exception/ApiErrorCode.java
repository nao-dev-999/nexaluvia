package test.nexaluvia.ecapi.api.exception;

/** Common API message identifiers and their HTTP status codes. */
public enum ApiErrorCode {
    INVALID_REQUEST("E-0001", 400),
    UNAUTHENTICATED("E-0002", 401),
    FORBIDDEN("E-0003", 403),
    NOT_FOUND("E-0004", 404),
    CONFLICT("E-0005", 409),
    RATE_LIMITED("E-0006", 429),
    INTERNAL_ERROR("E-0007", 500),
    UNAVAILABLE("E-0008", 503);

    private final String code;
    private final int status;

    ApiErrorCode(String code, int status) {
        this.code = code;
        this.status = status;
    }

    public String code() {
        return code;
    }

    public int status() {
        return status;
    }
}
