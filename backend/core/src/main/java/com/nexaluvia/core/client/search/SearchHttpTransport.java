package com.nexaluvia.core.client.search;

/** Transport returns HTTP status and body without logging the payload. */
@FunctionalInterface
public interface SearchHttpTransport {
    Response execute(String method, String path, String contentType, String body);

    record Response(int status, String body, String retryAfter) {
        public Response(int status, String body) {
            this(status, body, null);
        }
    }
}
