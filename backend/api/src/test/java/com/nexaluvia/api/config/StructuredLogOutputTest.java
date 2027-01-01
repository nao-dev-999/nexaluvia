
package com.nexaluvia.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import com.nexaluvia.core.component.ApplicationWarningLog;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        classes = StructuredLogOutputTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@ExtendWith(OutputCaptureExtension.class)
class StructuredLogOutputTest {

    private static final JsonMapper MAPPER =
            JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    private static final String API_ID = "AP0001";

    private String traceId;

    @SpringBootConfiguration
    static class TestApplication {
    }

    @BeforeEach
    void setUp() {

        traceId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        MDC.put("traceId", traceId);
        MDC.put("apiId", API_ID);
    }

    @AfterEach
    void tearDown() {
        MDC.remove("traceId");
        MDC.remove("apiId");
    }

    @Test
    void outputsAccessLog(CapturedOutput output) {

        StructuredApiLog.access(
                "GET",
                "/v1/products",
                200,
                null,
                "member:12345",
                "203.0.113.10",
                120L
        );

        JsonNode json = findLog(output, "access");

        assertCommonFields(json, "access");

        assertThat(json.path("method").asString())
                .isEqualTo("GET");

        assertThat(json.path("path").asString())
                .isEqualTo("/v1/products");

        assertThat(json.path("status").isIntegralNumber())
                .isTrue();

        assertThat(json.path("status").asInt())
                .isEqualTo(200);

        assertThat(json.path("code").isNull())
                .isTrue();

        assertThat(json.path("user").asString())
                .isEqualTo("member:12345");

        assertThat(json.path("target").isNull())
                .isTrue();

        assertThat(json.path("clientIp").asString())
                .isEqualTo("203.0.113.10");

        assertThat(json.path("elapsedMs").isIntegralNumber())
                .isTrue();

        assertThat(json.path("elapsedMs").asLong())
                .isEqualTo(120L);

        // Spring Bootの構造化ログではアクセスログにもlevelが出力される。
        assertThat(json.path("level").asString()).isEqualTo("INFO");
    }

    @Test
    void outputsApplicationErrorLog(CapturedOutput output) {

        var exception = new IllegalStateException(
                "password=secret-password"
        );

        StructuredApiLog.serverError(
                "ProductController",
                "E0007",
                exception
        );

        JsonNode json = findLog(output, "app");

        assertCommonFields(json, "app");

        assertThat(json.path("level").asString())
                .isEqualTo("ERROR");

        assertThat(json.path("logger").asString())
                .isEqualTo("ProductController");

        assertThat(json.path("code").asString())
                .isEqualTo("E0007");

        assertThat(json.path("error").isObject())
                .isTrue();

        assertThat(json.path("error").path("type").asString())
                .isEqualTo(IllegalStateException.class.getName());

        assertThat(json.path("error").path("stackTrace").isArray())
                .isTrue();

        // 例外メッセージに含まれる機密情報を出力しない。
        assertThat(json.toString())
                .doesNotContain("secret-password");
    }

    @Test
    void outputsDatabaseLog(CapturedOutput output) {

        var logger = LoggerFactory.getLogger("nexaluvia.db");

        logger.atInfo()
                .addKeyValue("logType", "db")
                .addKeyValue("sqlId", "ProductRepository.findAll")
                .addKeyValue("sql", "SELECT * FROM products")
                .addKeyValue("sqlSequence", 1L)
                .addKeyValue("operation", "SELECT")
                .addKeyValue("rows", 10L)
                .addKeyValue("result", "success")
                .addKeyValue("sqlState", (Object) null)
                .addKeyValue("elapsedMs", 12L)
                .addKeyValue("fetchElapsedMs", 2L)
                .log("DBアクセス");

        JsonNode json = findLog(output, "db");

        assertCommonFields(json, "db");

        assertThat(json.path("level").asString())
                .isEqualTo("INFO");

        assertThat(json.path("sqlId").asString())
                .isEqualTo("ProductRepository.findAll");

        assertThat(json.path("sql").asString())
                .isEqualTo("SELECT * FROM products");

        assertThat(json.path("sqlSequence").asLong())
                .isEqualTo(1L);

        assertThat(json.path("operation").asString())
                .isEqualTo("SELECT");

        assertThat(json.path("rows").asLong())
                .isEqualTo(10L);

        assertThat(json.path("result").asString())
                .isEqualTo("success");

        assertThat(json.path("sqlState").isNull())
                .isTrue();

        assertThat(json.path("elapsedMs").asLong())
                .isEqualTo(12L);

        assertThat(json.path("fetchElapsedMs").asLong())
                .isEqualTo(2L);
    }

    @Test
    void outputsExternalLog(CapturedOutput output) {

        var logger = LoggerFactory.getLogger("nexaluvia.external");

        logger.atInfo()
                .addKeyValue("logType", "external")
                .addKeyValue("system", "opensearch")
                .addKeyValue("operation", "商品の検索")
                .addKeyValue("event", "end")
                .addKeyValue("target", (Object) null)
                .addKeyValue("requestKey", (Object) null)
                .addKeyValue("result", "success")
                .addKeyValue("externalStatus", 200)
                .addKeyValue("externalCode", (Object) null)
                .addKeyValue("transactionId", (Object) null)
                .addKeyValue("retry", 0)
                .addKeyValue("elapsedMs", 80L)
                .log("外部サービス呼び出し");

        JsonNode json = findLog(output, "external");

        assertCommonFields(json, "external");

        assertThat(json.path("level").asString())
                .isEqualTo("INFO");

        assertThat(json.path("system").asString())
                .isEqualTo("opensearch");

        assertThat(json.path("operation").asString())
                .isEqualTo("商品の検索");

        assertThat(json.path("event").asString())
                .isEqualTo("end");

        assertThat(json.path("result").asString())
                .isEqualTo("success");

        assertThat(json.path("externalStatus").asInt())
                .isEqualTo(200);

        assertThat(json.path("externalCode").isNull())
                .isTrue();

        assertThat(json.path("retry").asInt())
                .isZero();

        assertThat(json.path("elapsedMs").asLong())
                .isEqualTo(80L);
    }

    @Test
    void outputsWarningInJapanTimeEvenWhenJvmUsesUtc(CapturedOutput output) {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            ApplicationWarningLog.responseTime(getClass(), API_ID, 1_500_000_000L);
            JsonNode json = findLog(output, "app");
            assertCommonFields(json, "app");
            assertThat(json.path("message").asString()).isEqualTo("目標応答時間を超えた");
            assertThat(json.path("level").asString()).isEqualTo("WARN");
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @Test
    void outputsNestedObject(CapturedOutput output) {

        var logger = LoggerFactory.getLogger("nexaluvia.app");

        logger.atError()
                .addKeyValue("logType", "app")
                .addKeyValue("error", Map.of(
                        "type", "IllegalStateException",
                        "stackTrace", List.of(
                                "ProductService.search(ProductService.java:30)"
                        )
                ))
                .log("エラーが発生した");

        JsonNode json = findLog(output, "app");

        assertThat(json.path("error").isObject())
                .isTrue();

        assertThat(json.path("error").path("stackTrace").isArray())
                .isTrue();
    }

    @Test
    void doesNotOutputUnapprovedMdcFields(CapturedOutput output) {

        MDC.put("password", "secret-password");
        MDC.put("paymentToken", "secret-token");

        try {

            StructuredApiLog.access(
                    "GET",
                    "/v1/products",
                    200,
                    null,
                    null,
                    "203.0.113.10",
                    10L
            );

            JsonNode json = findLog(output, "access");

            assertThat(json.has("password")).isFalse();
            assertThat(json.has("paymentToken")).isFalse();

            assertThat(json.toString())
                    .doesNotContain(
                            "secret-password",
                            "secret-token"
                    );

        } finally {
            MDC.remove("password");
            MDC.remove("paymentToken");
        }
    }

    private void assertCommonFields(
            JsonNode json,
            String logType) {

        assertThat(json.isObject()).isTrue();

        assertThat(json.path("logType").asString())
                .isEqualTo(logType);

        assertThat(json.path("traceId").asString())
                .isEqualTo(traceId);

        assertThat(json.path("apiId").asString())
                .isEqualTo(API_ID);

        assertTrue(json.hasNonNull("time"));

        OffsetDateTime time = OffsetDateTime.parse(
                json.path("time").asString());

        assertThat(time.getOffset())
                .isEqualTo(ZoneOffset.ofHours(9));

        assertThat(json.has("@version")).isFalse();
        assertThat(json.has("@timestamp")).isFalse();
        assertThat(json.has("level_value")).isFalse();
    }

    private JsonNode findLog(
            CapturedOutput output,
            String logType) {

        List<JsonNode> logs = output.getOut()
                .lines()
                .map(String::strip)
                .filter(line -> line.startsWith("{"))
                .map(MAPPER::readTree)
                .filter(json -> logType.equals(
                        json.path("logType").asString()))
                .filter(json -> traceId.equals(
                        json.path("traceId").asString()))
                .toList();

        assertThat(logs)
                .as("logType=%s, traceId=%s", logType, traceId)
                .hasSize(1);

        return logs.getFirst();
    }
}
