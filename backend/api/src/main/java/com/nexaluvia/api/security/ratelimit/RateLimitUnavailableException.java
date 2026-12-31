package com.nexaluvia.api.security.ratelimit;

/** Remote rate-limit backend failed or exceeded the time budget. */
public final class RateLimitUnavailableException extends RuntimeException {
    public RateLimitUnavailableException(Throwable cause) {
        super(cause);
    }
}
