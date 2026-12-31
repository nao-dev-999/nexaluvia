package com.nexaluvia.core.client.search;

import com.nexaluvia.core.component.ExternalCallLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Query the index alias only; post_filter excludes refinements from facet aggregation. */
public final class OpenSearchProductClient implements ProductSearchClient {
    private static final String PRODUCT_ID = "productId";
    private final SearchHttpTransport transport;
    private static final long OPEN_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long RETRY_BUDGET_NANOS = TimeUnit.SECONDS.toNanos(10);
    private final Circuit circuit = new Circuit();
    private final JsonMapper mapper = JsonMapper.builder().build();

    public OpenSearchProductClient(SearchHttpTransport transport) {
        this.transport = transport;
    }

    @Override
    public Result search(ProductSearchCriteria criteria) {
        long start = System.nanoTime();
        String body = mapper.writeValueAsString(query(criteria));
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean probe = circuit.acquire();
            Attempt result = call(body, attempt, start, probe);
            if (result.result() != null) return result.result();
            if (result.delayMs() < 0) break;
            pause(result.delayMs());
        }
        throw new SearchIndexException("Product search unavailable", false);
    }

    private Attempt call(String body, int attempt, long start, boolean probe) {
        var reply = ExternalCallLog.execute(new ExternalCallLog.Attempt(ExternalCallLog.Operation.SEARCH,
                null, null, attempt), Set.of(), false, () -> execute(body, attempt, start, probe));
        return reply.value();
    }

    private ExternalCallLog.Reply<Attempt> execute(String body, int attempt, long start, boolean probe) {
        SearchHttpTransport.Response response;
        try {
            response = transport.execute("POST", "/" + ProductIndexNames.ALIAS + "/_search", "application/json", body);
        } catch (SearchIndexException failure) {
            boolean closed = circuit.failed(probe);
            long delay = retryDelay(attempt, start, probe || !closed, failure.isRetryable() ? jitter() : -1);
            return failure(null, delay);
        }
        if (response.status() != 200) {
            int status = response.status();
            boolean closed = status >= 500 ? circuit.failed(probe) : circuit.completed(probe);
            long proposed = switch (status) {
                case 500, 502, 503, 504 -> jitter();
                case 429 -> retryAfter(response.retryAfter());
                default -> -1;
            };
            return failure(status, retryDelay(attempt, start, probe || !closed, proposed));
        }
        try {
            Result result = parse(mapper.readTree(response.body()));
            circuit.completed(probe);
            return new ExternalCallLog.Reply<>(new Attempt(result, -1), ExternalCallLog.Outcome.SUCCESS,
                    200, null, null, false);
        } catch (RuntimeException invalidResponse) {
            circuit.failed(probe);
            return failure(200, -1);
        }
    }

    private static ExternalCallLog.Reply<Attempt> failure(Integer status, long delay) {
        return new ExternalCallLog.Reply<>(new Attempt(null, delay), ExternalCallLog.Outcome.FAILURE,
                status, null, null, delay >= 0);
    }

    private static long retryDelay(int attempt, long start, boolean stopped, long proposed) {
        if (attempt != 0 || stopped || proposed < 0
                || System.nanoTime() - start + TimeUnit.MILLISECONDS.toNanos(3500 + proposed) > RETRY_BUDGET_NANOS) {
            return -1;
        }
        return proposed;
    }

    private static long jitter() {
        return ThreadLocalRandom.current().nextLong(300, 501);
    }

    private static long retryAfter(String header) {
        return "0".equals(header) ? 0 : "1".equals(header) ? 1000 : -1;
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new SearchIndexException("Product search interrupted", false);
        }
    }

    private record Attempt(Result result, long delayMs) {}

    /** Per-process circuit; after five consecutive failures, permit one probe after 30 seconds. */
    private static final class Circuit {
        private int failures;
        private long openedUntil;
        private boolean open;
        private boolean probing;

        synchronized boolean acquire() {
            if (!open) return false;
            if (System.nanoTime() - openedUntil < 0 || probing) {
                throw new SearchIndexException("Product search circuit open", false);
            }
            probing = true;
            return true;
        }

        synchronized boolean completed(boolean probe) {
            if (open && !probe) return false;
            failures = 0;
            open = false;
            probing = false;
            return true;
        }

        synchronized boolean failed(boolean probe) {
            if (open && !probe) return false;
            if (probe || ++failures >= 5) {
                openedUntil = System.nanoTime() + OPEN_NANOS;
                open = true;
                probing = false;
            }
            return !open;
        }
    }

    static Map<String, Object> query(ProductSearchCriteria c) {
        List<Object> must = new ArrayList<>();
        if (!c.keywords().isEmpty()) {
            List<Object> alternatives = new ArrayList<>();
            for (String field : List.of("name", "productCode", "categoryNames", "description")) {
                List<Object> words = new ArrayList<>();
                for (String word : c.keywords()) {
                    words.add(Map.of("match", Map.of(field, Map.of("query", word, "operator", "and"))));
                }
                alternatives.add(Map.of("bool", Map.of("must", words)));
            }
            must.add(Map.of("bool", Map.of("should", alternatives, "minimum_should_match", 1)));
        }
        List<Object> filter = new ArrayList<>();
        if (c.categoryId() != null) filter.add(Map.of("term", Map.of("categoryIds", c.categoryId())));
        List<Object> refinements = new ArrayList<>();
        var range = new LinkedHashMap<String, Integer>();
        if (c.priceMin() != null) range.put("gte", c.priceMin());
        if (c.priceMax() != null) range.put("lte", c.priceMax());
        if (!range.isEmpty()) refinements.add(Map.of("range", Map.of("amount", range)));
        if (!c.colors().isEmpty()) refinements.add(Map.of("terms", Map.of("colors", c.colors())));
        if (!c.sizes().isEmpty()) refinements.add(Map.of("terms", Map.of("sizes", c.sizes())));
        if (c.inStock()) refinements.add(Map.of("term", Map.of("available", true)));
        String sort = switch (c.sort()) {
            case RECOMMEND -> c.keywords().isEmpty() ? "publishedAt" : "_score";
            case NEW -> "publishedAt";
            case PRICE_ASC, PRICE_DESC -> "amount";
        };
        return Map.of("query", Map.of("bool", Map.of("must", must, "filter", filter)),
                "post_filter", Map.of("bool", Map.of("filter", refinements)),
                "from", c.offset(), "size", c.size(), "track_total_hits", true,
                "_source", List.of(PRODUCT_ID),
                "sort", List.of(Map.of(sort, c.sort() == ProductSearchCriteria.Sort.PRICE_ASC ? "asc" : "desc"),
                        Map.of(PRODUCT_ID, "desc")),
                "aggs", Map.of("colors", Map.of("terms", Map.of("field", "colors", "size", 50)),
                        "sizes", Map.of("terms", Map.of("field", "sizes", "size", 50))));
    }

    private static Result parse(JsonNode root) {
        var hits = root.path("hits");
        var total = hits.path("total");
        if (root.path("timed_out").asBoolean(true) || root.path("_shards").path("failed").asInt(-1) != 0
                || !"eq".equals(total.path("relation").asString()) || total.path("value").asLong(-1) < 0
                || !hits.path("hits").isArray()) {
            throw new SearchIndexException("Incomplete product search response", false);
        }
        var ids = new ArrayList<Long>();
        for (var hit : hits.path("hits")) {
            long id = hit.path("_source").path(PRODUCT_ID).asLong(-1);
            if (id <= 0) throw new SearchIndexException("Invalid product ID in index", false);
            ids.add(id);
        }
        return new Result(ids, total.path("value").asLong(),
                facets(root, "colors"), facets(root, "sizes"));
    }

    private static List<String> facets(JsonNode root, String key) {
        var buckets = root.path("aggregations").path(key).path("buckets");
        if (!buckets.isArray()) throw new SearchIndexException("Invalid product search facet", false);
        var options = new ArrayList<String>();
        for (var bucket : buckets) {
            var value = bucket.path("key");
            if (!value.isString()) throw new SearchIndexException("Invalid facet value", false);
            options.add(value.asString());
        }
        return options;
    }
}
