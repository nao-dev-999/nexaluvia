package test.nexaluvia.ecapi.api.exception;

/** Common API message identifiers and their HTTP status codes. */
public enum ApiErrorCode {
    INVALID_REQUEST("E0001", 400),
    UNAUTHENTICATED("E0002", 401),
    FORBIDDEN("E0003", 403),
    NOT_FOUND("E0004", 404),
    CONFLICT("E0005", 409),
    RATE_LIMITED("E0006", 429),
    INTERNAL_ERROR("E0007", 500),
    UNAVAILABLE("E0008", 503);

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
