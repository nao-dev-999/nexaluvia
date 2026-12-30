package com.nexaluvia.core.client.search;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OpenSearchIndexClientTest {
    private static final String INDEX = "products_20261230090000";

    @Test
    void sendsStableIdsAndChecksBulkItemFailures() {
        var document = new ProductSearchDocument(12L, "P12", "シャツ", null, "2026-12-30T00:00:00Z",
                List.of(2L), List.of("衣類"), List.of("S12"), List.of("白"), List.of("M"), 1500, true, null);
        var client = new OpenSearchIndexClient((method, path, type, body) -> {
            assertEquals("POST", method);
            assertEquals("/" + INDEX + "/_bulk", path);
            assertEquals("application/x-ndjson", type);
            assertTrue(body.startsWith("{\"index\":{\"_id\":\"12\"}}\n"));
            assertTrue(body.endsWith("\n"));
            return new SearchHttpTransport.Response(200, """
                    {"errors":true,"items":[{"index":{"status":429}}]}
                    """);
        });
        assertTrue(assertThrows(SearchIndexException.class, () -> client.write(INDEX, List.of(document))).isRetryable());
    }

    @Test
    void rejectsWildcardDeletionWithoutTransportCall() {
        var client = new OpenSearchIndexClient((method, path, type, body) -> {
            fail("Invalid generation must not reach OpenSearch");
            return null;
        });
        assertThrows(IllegalArgumentException.class, () -> client.delete("products_*"));
    }

    @Test
    void aliasSwitchUsesOneAtomicMutation() {
        String previous = "products_20261229090000";
        var current = new java.util.concurrent.atomic.AtomicBoolean();
        var client = new OpenSearchIndexClient((method, path, type, body) -> {
            if ("GET".equals(method)) {
                return new SearchHttpTransport.Response(200,
                        "{\"" + (current.get() ? INDEX : previous) + "\":{\"aliases\":{\"products\":{}}}}");
            }
            assertEquals("POST", method);
            assertEquals("/_aliases", path);
            assertTrue(body.contains("\"remove\""));
            assertTrue(body.contains("\"add\""));
            assertTrue(body.contains("\"must_exist\":true"));
            assertFalse(current.getAndSet(true));
            return new SearchHttpTransport.Response(200, "{\"acknowledged\":true}");
        });
        client.switchAlias(Optional.of(previous), INDEX);
        assertTrue(current.get());
    }
}
