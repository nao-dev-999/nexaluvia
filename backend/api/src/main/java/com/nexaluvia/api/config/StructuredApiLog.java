package com.nexaluvia.api.config;

import java.util.Arrays;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StructuredApiLog {

    public static final String ACCESS_LOGGER = "nexaluvia.access";
    public static final String APP_LOGGER = "nexaluvia.app";

    private static final Logger ACCESS =
            LoggerFactory.getLogger(ACCESS_LOGGER);

    private static final Logger APP =
            LoggerFactory.getLogger(APP_LOGGER);

    private StructuredApiLog() {}

    public static void access(
            String method,
            String path,
            int status,
            String code,
            String user,
            String clientIp,
            long elapsedMs) {

        try {
            ACCESS.atInfo()
                    .addKeyValue("logType", "access")
                    .addKeyValue("method", method)
                    .addKeyValue("path", path)
                    .addKeyValue("status", status)
                    .addKeyValue("code", code)
                    .addKeyValue("user", user)
                    .addKeyValue("target", (Object) null)
                    .addKeyValue("clientIp", clientIp)
                    .addKeyValue("elapsedMs", elapsedMs)
                    .log("APIアクセス");
        } catch (RuntimeException ignored) {
            // Logging failure must not affect business processing.
        }
    }

    public static void cartRead(int itemCount, long elapsedMs) {
        try {
            APP.atInfo()
                    .addKeyValue("logType", "app")
                    .addKeyValue("logger", "CartController")
                    .addKeyValue("code", (Object) null)
                    .addKeyValue("target", (Object) null)
                    .addKeyValue("error", (Object) null)
                    .addKeyValue("itemCount", itemCount)
                    .addKeyValue("elapsedMs", elapsedMs)
                    .log("カートを取得した");
        } catch (RuntimeException ignored) {
            // Logging failure must not affect the API response.
        }
    }

    public static void orderConfirmation(String orderNo, String statusCode) {
        try {
            APP.atInfo().addKeyValue("logType", "app")
                    .addKeyValue("logger", "OrderConfirmationController")
                    .addKeyValue("code", (Object) null).addKeyValue("target", orderNo)
                    .addKeyValue("error", (Object) null)
                    .addKeyValue("orderNo", orderNo).addKeyValue("statusCode", statusCode)
                    .log("注文の状態を反映した");
        } catch (RuntimeException ignored) {
            // Logging failure must not affect the API response.
        }
    }

    public static void serverError(
            String logger,
            String code,
            Throwable error) {
        try {
            APP.atError()
                    .addKeyValue("logType", "app")
                    .addKeyValue("logger", logger)
                    .addKeyValue("code", code)
                    .addKeyValue("target", (Object) null)
                    .addKeyValue("error", Map.of(
                            "type", error.getClass().getName(),
                            "stackTrace", Arrays.stream(error.getStackTrace())
                                    .map(StackTraceElement::toString)
                                    .toList()))
                    .log("API処理でエラーが発生した");
        } catch (RuntimeException ignored) {
            // Logging failure must not affect the exception response.
        }
    }
}
