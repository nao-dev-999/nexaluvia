package com.nexaluvia.core.client;

import java.time.Duration;

/** Atomically claim an unused OTP; infrastructure failures must throw, never return success. */
public interface MfaReplayStore {
    boolean claim(long adminId, String fingerprint, Duration ttl);
}
