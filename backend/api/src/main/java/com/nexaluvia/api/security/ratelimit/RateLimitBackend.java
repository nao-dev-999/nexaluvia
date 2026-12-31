package com.nexaluvia.api.security.ratelimit;

/** Atomic, shared rate-limit decision; a positive result is the wait in seconds. */
@FunctionalInterface
public interface RateLimitBackend {
    long retryAfterSeconds(String key, int capacity);
}
