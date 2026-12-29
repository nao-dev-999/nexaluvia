package com.nexaluvia.core.client.search;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class OpenSearchIndexClient implements SearchIndexClient {
    private static final String JSON = "application/json";
    private static final String MAPPING = """
            {
              "settings": {
                "number_of_shards": 1,
                "number_of_replicas": 1,
                "analysis": {
                  "analyzer": {
                    "product_text": {
                      "type": "custom",
                      "tokenizer": "kuromoji_tokenizer",
                      "filter": ["kuromoji_baseform", "cjk_width", "lowercase"]
                    },
                    "product_code": {
                      "type": "custom",
                      "tokenizer": "keyword",
                      "filter": ["cjk_width", "lowercase"]
                    }
                  }
                }
              },
              "mappings": {
                "dynamic": "strict",
                "properties": {
                  "productId": {"type": "long"},
                  "productCode": {"type": "text", "analyzer": "product_code", "fields": {"exact": {"type": "keyword"}}},
                  "name": {"type": "text", "analyzer": "product_text"},
                  "description": {"type": "text", "analyzer": "product_text"},
                  "publishedAt": {"type": "date"},
                  "categoryIds": {"type": "long"},
                  "categoryNames": {"type": "text", "analyzer": "product_text"},
                  "skuCodes": {"type": "keyword"},
                  "colors": {"type": "keyword"},
                  "sizes": {"type": "keyword"},
                  "amount": {"type": "integer"},
                  "available": {"type": "boolean"},
                  "imageKey": {"type": "keyword", "index": false, "doc_values": false}
                }
              }
            }
            """;

    private final SearchHttpTransport transport;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public OpenSearchIndexClient(SearchHttpTransport transport) {
        this.transport = transport;
    }

    @Override
    public Optional<String> currentIndex() {
        var response = transport.execute("GET", "/_alias/" + ProductIndexNames.ALIAS, JSON, "");
        if (response.status() == 404) {
            JsonNode error = mapper.readTree(response.body()).path("error");
            if (error.isString() && error.asString("").contains("alias [products] missing")
                    || "alias_missing_exception".equals(error.path("type").asString(""))) {
                return Optional.empty();
            }
        }
        JsonNode result = checked(response);
        if (!result.isObject() || result.size() != 1) {
            throw new SearchIndexException("Expected exactly one current product index", false);
        }
        return Optional.of(ProductIndexNames.requireGeneration(result.properties().iterator().next().getKey()));
    }

    @Override
    public void create(String index) {
        acknowledged(request("PUT", indexPath(index), JSON, MAPPING));
    }

    @Override
    public void write(String index, List<ProductSearchDocument> documents) {
        if (documents.isEmpty() || documents.size() > 1000) {
            throw new IllegalArgumentException("Expected 1 to 1000 documents");
        }
        StringBuilder body = new StringBuilder();
        for (var document : documents) {
            body.append(mapper.writeValueAsString(Map.of("index", Map.of("_id", Long.toString(document.productId())))))
                    .append('\n').append(mapper.writeValueAsString(document)).append('\n');
        }
        JsonNode response = request("POST", indexPath(index) + "/_bulk", "application/x-ndjson", body.toString());
        JsonNode items = response.path("items");
        if (!items.isArray() || items.size() != documents.size() || !response.path("errors").isBoolean()) {
            throw new SearchIndexException("Invalid bulk response", false);
        }
        boolean failed = response.path("errors").asBoolean(false);
        boolean retryable = true;
        for (JsonNode item : items) {
            int status = item.path("index").path("status").asInt(-1);
            if (status < 200 || status >= 300) {
                failed = true;
                retryable &= transientStatus(status);
            }
        }
        if (failed) {
            throw new SearchIndexException("Product bulk registration failed", retryable);
        }
    }

    @Override
    public long refreshCount(String index) {
        checkShards(request("POST", indexPath(index) + "/_refresh", JSON, ""));
        return count(index);
    }

    @Override
    public long count(String index) {
        JsonNode result = request("GET", indexPath(index) + "/_count", JSON, "");
        checkShards(result);
        long count = result.path("count").asLong(-1);
        if (count < 0) {
            throw new SearchIndexException("Invalid index count", false);
        }
        return count;
    }

    @Override
    public void switchAlias(Optional<String> previous, String next) {
        ProductIndexNames.requireGeneration(next);
        if (!currentIndex().equals(previous)) {
            throw new SearchIndexException("Current product alias changed", false);
        }
        List<Map<String, Object>> actions = new ArrayList<>();
        previous.ifPresent(old -> actions.add(Map.of("remove", Map.of(
                "index", ProductIndexNames.requireGeneration(old), "alias", ProductIndexNames.ALIAS, "must_exist", true))));
        actions.add(Map.of("add", Map.of("index", next, "alias", ProductIndexNames.ALIAS)));
        JsonNode result = request("POST", "/_aliases", JSON, mapper.writeValueAsString(Map.of("actions", actions)));
        acknowledged(result);
        if (result.path("errors").asBoolean(false) || !currentIndex().equals(Optional.of(next))) {
            throw new SearchIndexException("Product alias switch not verified", false);
        }
    }

    @Override
    public List<Generation> generations() {
        JsonNode result = request("GET",
                "/products_*/_alias?expand_wildcards=open,closed&allow_no_indices=true&ignore_unavailable=true", JSON, "");
        List<Generation> generations = new ArrayList<>();
        for (var entry : result.properties()) {
            if (!ProductIndexNames.isGeneration(entry.getKey())) {
                continue;
            }
            JsonNode aliases = entry.getValue().path("aliases");
            if (!aliases.isObject()) {
                throw new SearchIndexException("Invalid alias listing", false);
            }
            var names = new HashSet<String>();
            for (var alias : aliases.properties()) {
                names.add(alias.getKey());
            }
            generations.add(new Generation(entry.getKey(), names));
        }
        return List.copyOf(generations);
    }

    @Override
    public void delete(String index) {
        String path = indexPath(index);
        if (generations().stream().noneMatch(g -> g.name().equals(index) && g.aliases().isEmpty())) {
            throw new SearchIndexException("Refusing to delete an aliased or unknown index", false);
        }
        acknowledged(request("DELETE", path, JSON, ""));
    }

    private static String indexPath(String index) {
        return "/" + ProductIndexNames.requireGeneration(index);
    }

    private JsonNode request(String method, String path, String contentType, String body) {
        return checked(transport.execute(method, path, contentType, body));
    }

    private JsonNode checked(SearchHttpTransport.Response response) {
        if (response.status() < 200 || response.status() >= 300) {
            throw new SearchIndexException("OpenSearch HTTP status " + response.status(), transientStatus(response.status()));
        }
        return mapper.readTree(response.body());
    }

    private static boolean transientStatus(int status) {
        return status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    private static void acknowledged(JsonNode response) {
        if (!response.path("acknowledged").asBoolean(false)) {
            throw new SearchIndexException("OpenSearch operation not acknowledged", false);
        }
    }

    private static void checkShards(JsonNode response) {
        if (response.path("_shards").path("failed").asInt(-1) != 0) {
            throw new SearchIndexException("OpenSearch shard operation failed", false);
        }
    }
}
