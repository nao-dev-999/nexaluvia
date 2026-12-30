package com.nexaluvia.core.client.search;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface SearchIndexClient {
    Optional<String> currentIndex();
    void create(String index);
    void write(String index, List<ProductSearchDocument> documents);
    long refreshCount(String index);
    long count(String index);
    void switchAlias(Optional<String> previous, String next);
    List<Generation> generations();
    void delete(String index);

    record Generation(String name, Set<String> aliases) {
        public Generation {
            aliases = Set.copyOf(aliases);
        }
    }
}
