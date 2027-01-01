
package com.nexaluvia.core.component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Application warnings for continued processing and a missed response-time target. */
public final class ApplicationWarningLog {

    private static final Set<String> THREE_SECOND_APIS =
            Set.of("AP0015", "AP0017", "AP0051", "AP0052", "AP0063");

    public enum ContinuedFailure {

        ELASTICACHE("ElastiCacheに接続できないが処理を継続した"),
        OPENSEARCH("OpenSearchに接続できないが処理を継続した"),
        PASSWORD_CHECK("漏えいパスワードを確認できないが処理を継続した");

        private final String message;

        ContinuedFailure(String message) {
            this.message = message;
        }
    }

    private ApplicationWarningLog() {}

    /** Call only when the caller follows a designed fallback and continues processing. */
    public static void continuedAfterFailure(
            Class<?> source,
            ContinuedFailure event,
            Throwable error) {

        try {
            emit(source, event.message, Map.of(
                    "type", error.getClass().getName(),
                    "stackTrace", Arrays.stream(error.getStackTrace())
                            .map(StackTraceElement::toString)
                            .toList()));
        } catch (RuntimeException ignored) {
            // A logging failure must not change the operation's result.
        }
    }

    /** Uses the API response-time design, not the separate maximum timeout. */
    public static void responseTime(
            Class<?> source,
            String apiId,
            long elapsedNanos) {

        try {
            if (apiId == null || !apiId.matches("AP[0-9]{4}")) {
                return;
            }

            long targetNanos = TimeUnit.SECONDS.toNanos(
                    THREE_SECOND_APIS.contains(apiId) ? 3 : 1);

            if (elapsedNanos > targetNanos) {
                emit(source, "目標応答時間を超えた", null);
            }

        } catch (RuntimeException ignored) {
            // A logging failure must not change the response.
        }
    }

    private static void emit(
            Class<?> source,
            String message,
            Map<String, Object> error) {

        var fields = new LinkedHashMap<String, Object>();

        fields.put("logger", source.getSimpleName());
        fields.put("message", message);
        fields.put("code", null);
        fields.put("target", null);
        fields.put("error", error);

        IntegrationLog.emit(
                BusinessAppLog.LOGGER,
                "app",
                IntegrationLog.Level.WARN,
                IntegrationLog.Context.capture(),
                fields);
    }
}
