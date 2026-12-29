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
    UNAVAILABLE("E0008", 503),
    E1001("E1001", 409),
    E1002("E1002", 409),
    E1003("E1003", 422),
    E1004("E1004", 422),
    E1005("E1005", 422),
    E2001("E2001", 422),
    E2002("E2002", 503),
    E2003("E2003", 409),
    E2004("E2004", 409),
    E2005("E2005", 422),
    E2006("E2006", 422),
    E2007("E2007", 400),
    E2008("E2008", 423),
    E2009("E2009", 422),
    E2010("E2010", 422),
    E3001("E3001", 422),
    E3002("E3002", 422),
    E3003("E3003", 409),
    E3004("E3004", 422),
    E4001("E4001", 401),
    E4002("E4002", 423),
    E4003("E4003", 422),
    E4004("E4004", 422),
    E4005("E4005", 401),
    E4006("E4006", 422),
    E4007("E4007", 409),
    E5001("E5001", 422),
    E5002("E5002", 422),
    E5003("E5003", 409),
    E5004("E5004", 422),
    E5005("E5005", 422),
    E5006("E5006", 409),
    E5007("E5007", 422),
    E5008("E5008", 403),
    E5009("E5009", 409),
    E5010("E5010", 422),
    E5011("E5011", 422),
    E5012("E5012", 422),
    E5013("E5013", 409),
    E5014("E5014", 409),
    E5015("E5015", 422),
    E5016("E5016", 422),
    E5017("E5017", 422),
    E5018("E5018", 409);

    private final String code;
    private final int status;

    ApiErrorCode(String code, int status) {
        this.code = code;
        this.status = status;
    }

    public static java.util.Optional<ApiErrorCode> fromCode(String code) {
        return java.util.Arrays.stream(values()).filter(value -> value.code.equals(code)).findFirst();
    }

    public String code() {
        return code;
    }

    public int status() {
        return status;
    }
}
