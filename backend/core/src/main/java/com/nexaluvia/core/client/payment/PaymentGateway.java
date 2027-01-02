package com.nexaluvia.core.client.payment;

import java.time.Instant;

/** Provider-independent IF0001 boundary. Never persist or log the payment token. */
public interface PaymentGateway {
    enum Status { AUTHORIZED, DECLINED, CHALLENGE, UNAVAILABLE, UNKNOWN }

    record Result(Status status, String transactionId, Instant expiresAt, String nextActionUrl) {}

    boolean available();

    Result authorize(String orderNo, int amount, String token, String idempotencyKey, Instant now);

    Result lookupChallenge(String transactionId);
}
