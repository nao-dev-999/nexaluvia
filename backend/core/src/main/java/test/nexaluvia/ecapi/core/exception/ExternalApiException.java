package test.nexaluvia.ecapi.core.exception;

/** A client-layer failure; the service must decide how to continue or convert it. */
public final class ExternalApiException extends RuntimeException {
    public enum Result {
        FAILED, NO_RESPONSE
    }

    private final String partner;
    private final String operation;
    private final Result result;

    public ExternalApiException(String partner, String operation, Result result, Throwable cause) {
        super("External service operation failed", cause);
        this.partner = java.util.Objects.requireNonNull(partner);
        this.operation = java.util.Objects.requireNonNull(operation);
        this.result = java.util.Objects.requireNonNull(result);
    }

    public String partner() { return partner; }
    public String operation() { return operation; }
    public Result result() { return result; }
}
