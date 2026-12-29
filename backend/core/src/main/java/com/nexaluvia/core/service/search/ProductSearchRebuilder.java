package com.nexaluvia.core.service.search;

import com.nexaluvia.core.client.search.ProductIndexNames;
import com.nexaluvia.core.client.search.ProductSearchDocument;
import com.nexaluvia.core.client.search.SearchIndexClient;
import com.nexaluvia.core.client.search.SearchIndexException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** BT0005 must hold its exclusive advisory lock for the whole operation. */
public final class ProductSearchRebuilder {
    private static final int PAGE_SIZE = 1000;
    private static final int MAX_RETRIES = 3;
    private static final Duration RETRY_DELAY = Duration.ofSeconds(30);
    private final SearchIndexClient client;
    private final ProductSearchSource source;
    private final Sleeper sleeper;

    public ProductSearchRebuilder(SearchIndexClient client, ProductSearchSource source) {
        this(client, source, delay -> Thread.sleep(delay.toMillis()));
    }

    ProductSearchRebuilder(SearchIndexClient client, ProductSearchSource source, Sleeper sleeper) {
        this.client = client;
        this.source = source;
        this.sleeper = sleeper;
    }

    public Result rebuild(Instant runAt, Instant startedAt) {
        requireNoTransaction();
        String next = ProductIndexNames.at(startedAt);
        Optional<String> previous = client.currentIndex();
        previous.ifPresent(ProductIndexNames::requireGeneration);
        if (previous.isPresent() && next.compareTo(previous.orElseThrow()) <= 0) {
            throw new SearchBuildException("B0502", null);
        }
        long oldCount = previous.map(client::count).orElse(0L);
        boolean created = false;
        boolean switching = false;
        long written;
        try {
            client.create(next);
            created = true;
            written = populate(next, runAt);
            long actual = client.refreshCount(next);
            if (actual != written) {
                throw new SearchBuildException("B0502", null);
            }
            if (previous.isPresent() && actual <= threshold(oldCount)) {
                throw new SearchBuildException("B0501", null);
            }
            switching = true;
            client.switchAlias(previous, next);
        } catch (RuntimeException failure) {
            if (created && !switching) {
                cleanupFailed(next, failure);
            }
            // Once switching has been attempted its outcome may be unknown.
            // Never delete the new generation until a later locked execution verifies aliases.
            if (failure instanceof SearchBuildException buildFailure) {
                throw buildFailure;
            }
            throw new SearchBuildException("B0502", failure);
        }
        return new Result(next, written, prune(previous));
    }

    private long populate(String next, Instant runAt) {
        long cursor = 0;
        long written = 0;
        while (true) {
            List<ProductSearchSource.Product> page = source.readAfter(cursor, PAGE_SIZE, runAt);
            requireNoTransaction();
            if (page.isEmpty()) {
                return written;
            }
            if (page.size() > PAGE_SIZE) {
                throw new IllegalStateException("Oversized search source page");
            }
            List<ProductSearchDocument> documents = new ArrayList<>();
            for (var product : page) {
                if (product.id() <= cursor) {
                    throw new IllegalStateException("Search source is not strictly ordered");
                }
                cursor = product.id();
                ProductSearchProjector.project(product).ifPresent(documents::add);
            }
            if (!documents.isEmpty()) {
                writeWithRetry(next, List.copyOf(documents));
                written += documents.size();
            }
        }
    }

    private void writeWithRetry(String index, List<ProductSearchDocument> documents) {
        for (int attempt = 0; ; attempt++) {
            try {
                client.write(index, documents);
                return;
            } catch (SearchIndexException failure) {
                if (!failure.isRetryable() || attempt == MAX_RETRIES) {
                    throw failure;
                }
                try {
                    sleeper.sleep(RETRY_DELAY);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new SearchBuildException("B0502", interrupted);
                }
            }
        }
    }

    private static long threshold(long oldCount) {
        return oldCount - oldCount / 10 - (oldCount % 10 == 0 ? 0 : 1);
    }

    private void cleanupFailed(String next, RuntimeException failure) {
        try {
            if (client.generations().stream().anyMatch(g -> g.name().equals(next) && g.aliases().isEmpty())) {
                client.delete(next);
            }
        } catch (RuntimeException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    private List<String> prune(Optional<String> previous) {
        if (previous.isEmpty()) {
            return List.of();
        }
        List<String> failures = new ArrayList<>();
        try {
            for (var generation : client.generations()) {
                if (ProductIndexNames.isGeneration(generation.name()) && generation.aliases().isEmpty()
                        && generation.name().compareTo(previous.orElseThrow()) < 0) {
                    try {
                        client.delete(generation.name());
                    } catch (RuntimeException failure) {
                        failures.add(generation.name());
                    }
                }
            }
        } catch (RuntimeException failure) {
            failures.add("generation-list");
        }
        return List.copyOf(failures);
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("OpenSearch must run outside DB transactions");
        }
    }

    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration delay) throws InterruptedException;
    }

    public record Result(String index, long count, List<String> cleanupFailures) {
        public Result {
            cleanupFailures = List.copyOf(cleanupFailures);
        }
    }
}
