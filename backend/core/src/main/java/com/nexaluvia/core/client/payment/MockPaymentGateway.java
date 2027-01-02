package com.nexaluvia.core.client.payment;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Explicit development-only mock; no network traffic or persistent card data. */
public final class MockPaymentGateway implements PaymentGateway {
    private final boolean enabled;
    private final PaymentCircuitBreaker circuit;

    public MockPaymentGateway(boolean enabled, PaymentCircuitBreaker circuit) {
        this.enabled = enabled;
        this.circuit = circuit;
    }

    @Override
    public boolean available() { return enabled && circuit.available(); }

    @Override
    public Result authorize(String orderNo, int amount, String token, String key, Instant now) {
        if (!enabled) return outcome(Status.UNAVAILABLE);
        var permit = circuit.acquire();
        if (permit.isEmpty()) return outcome(Status.UNAVAILABLE);
        if (!key.equals(orderNo + "-auth") || amount <= 0) throw new IllegalArgumentException("Invalid authorization");
        String transactionId = "mock-" + orderNo;
        Result result = switch (token) {
            case "mock-success" -> new Result(Status.AUTHORIZED, transactionId, now.plus(60, ChronoUnit.DAYS), null);
            case "mock-challenge" -> challenge(transactionId);
            case "mock-timeout" -> outcome(Status.UNKNOWN);
            case "mock-unavailable" -> outcome(Status.UNAVAILABLE);
            default -> outcome(Status.DECLINED);
        };
        if (result.status() == Status.UNAVAILABLE || result.status() == Status.UNKNOWN) circuit.failed(permit.get());
        else circuit.completed(permit.get());
        return result;
    }

    @Override
    public Result lookupChallenge(String transactionId) {
        if (!available()) return outcome(Status.UNAVAILABLE);
        if (transactionId == null || !transactionId.matches("mock-[0-9]{16}")) return outcome(Status.UNKNOWN);
        return challenge(transactionId);
    }

    private static Result challenge(String transactionId) {
        // A reserved invalid domain: demonstrates the response shape without sending customers to a real site.
        return new Result(Status.CHALLENGE, transactionId, null, "https://example.invalid/mock-3ds/" + transactionId);
    }

    private static Result outcome(Status status) { return new Result(status, null, null, null); }
}
