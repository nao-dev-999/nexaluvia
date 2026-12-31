package com.nexaluvia.core.client.search;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "NEXALUVIA_TEST_OPENSEARCH", matches = "true")
class OpenSearchIntegrationTest {
    @Test
    void japaneseSearchAndAtomicGenerationSwitch() {
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            SearchHttpTransport transport = (method, path, type, body) -> {
                try {
                    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:9200" + path))
                            .timeout(Duration.ofSeconds(20)).header("Content-Type", type)
                            .method(method, body.isEmpty() ? HttpRequest.BodyPublishers.noBody()
                                    : HttpRequest.BodyPublishers.ofString(body)).build();
                    var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                    return new SearchHttpTransport.Response(response.statusCode(), response.body());
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(failure);
                } catch (IOException failure) {
                    throw new IllegalStateException(failure);
                }
            };
            var client = new OpenSearchIndexClient(transport);
            String first = "products_20261229090000";
            String second = "products_20261230090000";
            assertTrue(client.currentIndex().isEmpty());
            client.create(first);
            var product = new ProductSearchDocument(1, "ＡＢＣ１２３", "綿のシャツ", "着心地のよい衣類",
                    "2026-12-29T00:00:00Z", List.of(1L, 2L), List.of("衣類", "シャツ"),
                    List.of("SKU1"), List.of("白"), List.of("M"), 1000, true, null);
            client.write(first, List.of(product));
            client.write(first, List.of(product));
            assertEquals(1L, client.refreshCount(first));
            client.switchAlias(Optional.empty(), first);
            assertMatches(transport, "{\"query\":{\"match\":{\"name\":\"シャツ\"}}}");
            assertMatches(transport, "{\"query\":{\"match\":{\"productCode\":\"abc123\"}}}");
            var search = new OpenSearchProductClient(transport);
            var criteria = new ProductSearchCriteria(List.of("綿", "シャツ"), 1L, null, null,
                    List.of("白"), List.of("M"), true, ProductSearchCriteria.Sort.RECOMMEND, 1, 20);
            var result = search.search(criteria);
            assertEquals(List.of(1L), result.ids());
            assertEquals(1L, result.total());
            assertEquals(List.of("白"), result.colors());
            var filtered = search.search(new ProductSearchCriteria(List.of("シャツ"), 1L, null, null,
                    List.of("黒"), List.of(), false, ProductSearchCriteria.Sort.NEW, 1, 20));
            assertEquals(0L, filtered.total());
            assertEquals(List.of("白"), filtered.colors());
            client.create(second);
            client.write(second, List.of(product));
            assertEquals(1L, client.refreshCount(second));
            assertEquals(Optional.of(first), client.currentIndex());
            client.switchAlias(Optional.of(first), second);
            assertEquals(Optional.of(second), client.currentIndex());
            assertMatches(transport, "{\"query\":{\"term\":{\"colors\":\"白\"}}}");
            assertThrows(SearchIndexException.class, () -> client.delete(second));
            client.delete(first);
        }
    }

    private static void assertMatches(SearchHttpTransport transport, String query) {
        var response = transport.execute("POST", "/products/_search", "application/json", query);
        assertEquals(200, response.status());
        assertEquals(1L, JsonMapper.builder().build().readTree(response.body())
                .path("hits").path("total").path("value").asLong(-1));
    }
}
