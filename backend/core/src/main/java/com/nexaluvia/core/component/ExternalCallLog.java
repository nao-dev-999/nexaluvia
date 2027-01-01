package com.nexaluvia.core.component;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/** One invocation of this wrapper is one attempt; the client owns business and retry decisions. */
public final class ExternalCallLog {

    public enum Operation {
        AUTHORIZE("IF0001", "与信", true),
        VOID("IF0001", "与信の取り消し", true),
        REFUND("IF0001", "返金", true),
        PAYMENT_LOOKUP("IF0001", "照会", false),
        SHIPMENT_LOOKUP("IF0002", "配送状況の取得", false),
        SEARCH("opensearch", "商品の検索", false),
        S3_SAVE("s3", "CSVの保存", false),
        S3_GET("s3", "CSVの取得", false);

        final String system;
        final String label;
        final boolean logStart;

        Operation(String system, String label, boolean logStart) {
            this.system = system;
            this.label = label;
            this.logStart = logStart;
        }
    }

    public enum Outcome {
        SUCCESS, DECLINED, FAILURE, TIMEOUT
    }

    /** Only approved provider error codes may be recorded. Never use a response body here. */
    public record Reply<T>(
            T value,
            Outcome outcome,
            Integer status,
            String externalCode,
            String verifiedTransactionId,
            boolean willRetry) {

        public Reply {
            Objects.requireNonNull(outcome);
        }
    }

    /** Numeric business identifiers, with the idempotency key constructed from the design. */
    public record Attempt(
            Operation operation,
            String target,
            String requestKey,
            int retry) {

        public Attempt {
            Objects.requireNonNull(operation);

            if (retry < 0) {
                throw new IllegalArgumentException("Negative retry count");
            }

            if (target != null && !target.matches("[0-9]{1,20}")) {
                throw new IllegalArgumentException("Invalid business identifier");
            }

            if (requestKey != null && !validKey(operation, target, requestKey)) {
                throw new IllegalArgumentException("Invalid idempotency key");
            }
        }

        private static boolean validKey(
                Operation operation, String target, String key) {

            if (target == null || !target.matches("[0-9]{16}")) {
                return false;
            }

            return switch (operation) {
                case AUTHORIZE -> key.equals(target + "-auth");
                case VOID -> key.equals(target + "-void");
                case REFUND -> key.matches(target + "-refund-[0-9]{1,20}");
                default -> false;
            };
        }
    }

    private ExternalCallLog() {}

    public static <T> Reply<T> execute(
            Attempt attempt,
            Set<String> approvedExternalCodes,
            boolean retryOnException,
            Supplier<Reply<T>> call) {

        Objects.requireNonNull(attempt);
        Objects.requireNonNull(approvedExternalCodes);
        Objects.requireNonNull(call);

        var context = IntegrationLog.Context.capture();

        if (attempt.operation().logStart) {
            emit(context, attempt, "start",
                    null, null, null, null, false, null);
        }

        long start = System.nanoTime();
        Reply<T> reply;

        try {
            reply = Objects.requireNonNull(call.get());

        } catch (RuntimeException failure) {

            emit(context, attempt, "end",
                    isTimeout(failure)
                            ? Outcome.TIMEOUT
                            : Outcome.FAILURE,
                    null, null, null,
                    retryOnException, elapsed(start));

            throw failure;
        }

        String code =
                reply.outcome() != Outcome.SUCCESS
                        && reply.externalCode() != null
                        && approvedExternalCodes.contains(reply.externalCode())
                        && reply.externalCode().matches("[A-Za-z0-9_.-]{1,64}")
                        ? reply.externalCode()
                        : null;

        // The provider-specific client must verify that this is a transaction identifier,
        // not a token or other credential, before supplying it.
        String tx =
                "IF0001".equals(attempt.operation().system)
                        && reply.verifiedTransactionId() != null
                        && reply.verifiedTransactionId()
                        .matches("[A-Za-z0-9_-]{1,128}")
                        ? reply.verifiedTransactionId()
                        : null;

        Integer status =
                reply.status() != null
                        && reply.status() >= 100
                        && reply.status() <= 599
                        ? reply.status()
                        : null;

        emit(context, attempt, "end",
                reply.outcome(), status, code, tx,
                reply.willRetry(), elapsed(start));

        return reply;
    }

    private static long elapsed(long start) {
        return TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - start);
    }

    private static boolean isTimeout(Throwable failure) {

        for (int i = 0;
             failure != null && i < 32;
             i++, failure = failure.getCause()) {

            if (failure instanceof SocketTimeoutException
                    || failure instanceof HttpTimeoutException
                    || failure instanceof TimeoutException) {
                return true;
            }
        }

        return false;
    }

    private static void emit(
            IntegrationLog.Context context,
            Attempt attempt,
            String event,
            Outcome outcome,
            Integer status,
            String code,
            String transactionId,
            boolean retry,
            Long elapsed) {

        var fields = new LinkedHashMap<String, Object>();

        fields.put("system", attempt.operation().system);
        fields.put("operation", attempt.operation().label);
        fields.put("event", event);
        fields.put("target", attempt.target());
        fields.put("requestKey", attempt.requestKey());

        fields.put("result", outcome == null ? null : switch (outcome) {
            case SUCCESS -> "success";
            case DECLINED, FAILURE -> "failure";
            case TIMEOUT -> "timeout";
        });

        fields.put("externalStatus", status);
        fields.put("externalCode", code);
        fields.put("transactionId", transactionId);
        fields.put("retry", attempt.retry());
        fields.put("elapsedMs", elapsed);

        IntegrationLog.Level level =
                outcome == null
                        || outcome == Outcome.SUCCESS
                        || outcome == Outcome.DECLINED
                        ? IntegrationLog.Level.INFO
                        : retry
                        ? IntegrationLog.Level.WARN
                        : IntegrationLog.Level.ERROR;

        IntegrationLog.emit(
                IntegrationLog.EXTERNAL_LOGGER,
                "external",
                level,
                context,
                fields);
    }
}
