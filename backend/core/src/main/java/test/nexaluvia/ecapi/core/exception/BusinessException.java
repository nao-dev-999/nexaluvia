package test.nexaluvia.ecapi.core.exception;

/** A known business failure. HTTP status and public message are resolved only at the API layer. */
public final class BusinessException extends RuntimeException {
    private final String code;
    private final String target;

    public BusinessException(String code) {
        this(code, null);
    }

    public BusinessException(String code, String target) {
        super("Business rule rejected");
        if (code == null || !code.matches("E[0-9]{4}")) {
            throw new IllegalArgumentException("Invalid business error code");
        }
        this.code = code;
        this.target = target;
    }

    public String code() { return code; }
    public String target() { return target; }
}
