package com.nexaluvia.core.client.search;

public final class SearchIndexException extends RuntimeException {
    private final boolean retryable;

    public SearchIndexException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
