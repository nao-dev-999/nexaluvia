package com.nexaluvia.core.service.search;

/** Batch caller records the message ID and maps it to the batch exit status. */
public final class SearchBuildException extends RuntimeException {
    private final String code;

    public SearchBuildException(String code, Throwable cause) {
        super(code, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
