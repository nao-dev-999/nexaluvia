package com.nexaluvia.core.client.search;

import static org.junit.jupiter.api.Assertions.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OpenSearchProductClientTest {
    private static final String RESPONSE = """
            {"timed_out":false,"_shards":{"failed":0},
             "hits":{"total":{"value":12,"relation":"eq"},"hits":[{"_source":{"productId":41}},{"_source":{"productId":3}}]},
             "aggregations":{"colors":{"buckets":[{"key":"白"}]},"sizes":{"buckets":[{"key":"M"}]}}}
            """;

    private static ProductSearchCriteria criteria() {
        return new ProductSearchCriteria(List.of("shirt", "白"), 42L, 100, 5000, List.of("白"),
                List.of("M"), true, ProductSearchCriteria.Sort.RECOMMEND, 2, 20);
    }

    @Test
    void searchUsesAliasExactTotalStableSortAndUnfilteredFacets() {
        var client = new OpenSearchProductClient((method, path, type, body) -> {
            assertEquals("POST", method);
            assertEquals("/products/_search", path);
            var request = JsonMapper.builder().build().readTree(body);
            assertEquals(20, request.get("from").asInt());
            assertTrue(request.path("track_total_hits").asBoolean());
            assertEquals(4, request.at("/query/bool/must/0/bool/should").size());
            assertEquals(2, request.at("/query/bool/must/0/bool/should/0/bool/must").size());
            assertEquals("and", request.at("/query/bool/must/0/bool/should/0/bool/must/0/match/name/operator").asString());
            assertEquals(1, request.at("/query/bool/filter").size());
            assertEquals(4, request.at("/post_filter/bool/filter").size());
            assertEquals("desc", request.at("/sort/1/productId").asString());
            assertEquals(50, request.at("/aggs/colors/terms/size").asInt());
            return new SearchHttpTransport.Response(200, RESPONSE);
        });
        assertEquals(new ProductSearchClient.Result(List.of(41L, 3L), 12, List.of("白"), List.of("M")),
                client.search(criteria()));
    }

    @Test
    void retriesAtMostOnceWhenProviderAllowsIt() {
        var calls = new ArrayList<String>();
        var client = new OpenSearchProductClient((method, path, type, body) -> {
            calls.add(body);
            return calls.size() == 1 ? new SearchHttpTransport.Response(429, "", "0")
                    : new SearchHttpTransport.Response(200, RESPONSE);
        });
        assertEquals(12, client.search(criteria()).total());
        assertEquals(2, calls.size());
        assertEquals(calls.getFirst(), calls.getLast());
    }

    @Test
    void rejectsPartialResponsesWithoutExposingPayload() {
        var client = new OpenSearchProductClient((method, path, type, body) ->
                new SearchHttpTransport.Response(200, RESPONSE.replace("\"failed\":0", "\"failed\":1")));
        assertThrows(SearchIndexException.class, () -> client.search(criteria()));
    }

    @Test
    void circuitStopsAfterFiveNonRetryableTransportFailures() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var client = new OpenSearchProductClient((method, path, type, body) -> {
            calls.incrementAndGet();
            throw new SearchIndexException("unavailable", false);
        });
        for (int i = 0; i < 6; i++) assertThrows(SearchIndexException.class, () -> client.search(criteria()));
        assertEquals(5, calls.get());
    }
}
