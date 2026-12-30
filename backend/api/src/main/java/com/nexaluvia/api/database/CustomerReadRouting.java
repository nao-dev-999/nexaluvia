package com.nexaluvia.api.database;

import java.util.function.Supplier;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Select the reader only before starting a customer product-detail/category transaction. */
public final class CustomerReadRouting {
    private static final ThreadLocal<Boolean> READER = new ThreadLocal<>();

    private CustomerReadRouting() {}

    public static <T> T read(String apiId, Supplier<T> work) {
        if (!"AP0002".equals(apiId) && !"AP0003".equals(apiId)) {
            throw new IllegalArgumentException("Reader is not permitted for this API");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive() || readerSelected()) {
            throw new IllegalStateException("Reader must be selected before starting a transaction");
        }
        READER.set(Boolean.TRUE);
        try {
            return work.get();
        } finally {
            READER.remove();
        }
    }

    static boolean readerSelected() {
        return Boolean.TRUE.equals(READER.get());
    }
}
