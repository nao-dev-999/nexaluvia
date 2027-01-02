package com.nexaluvia.api.service.order;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.api.exception.ApiValidationException;
import com.nexaluvia.api.service.cart.CartCache;
import com.nexaluvia.core.client.payment.MockPaymentGateway;
import com.nexaluvia.core.client.payment.PaymentCircuitBreaker;
import com.nexaluvia.core.client.payment.PaymentGateway;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.Prepared;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.State;
import com.nexaluvia.core.service.order.OrderPolicy;
import com.nexaluvia.core.service.order.ShippingPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderConfirmationApplicationServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00Z");
    private static final CartOwner GUEST = new CartOwner(null, UUID.fromString("00000000-0000-4000-8000-000000000001"));
    private static final String KEY = "test-idempotency-key";
    private static final String NO = "2701020000000101";
    private static final String EMAIL = "test@example.invalid";
    private final List<String> calls = new ArrayList<>();
    private final StubTransactions transactions = new StubTransactions();
    private final StubGateway gateway = new StubGateway();
    private final CartCache cache = new CartCache(null, null) {
        @Override public void invalidate(CartOwner owner) { calls.add("evict"); }
    };
    private final jakarta.validation.ValidatorFactory validators = jakarta.validation.Validation.buildDefaultValidatorFactory();
    private final OrderRequestValidator validator = new OrderRequestValidator(
            new ShippingPolicy(550, 1100, 5000, List.of("90")),
            new OrderPolicy("v1", Map.of("1000001", "東京都"), Set.of(), 100000, 3),
            validators.getValidator());
    private final OrderConfirmationApplicationService service = new OrderConfirmationApplicationService(
            validator, transactions, gateway, cache, Clock.fixed(NOW, ZoneOffset.UTC));

    @org.junit.jupiter.api.AfterEach
    void closeValidator() { validators.close(); }

    @Test
    void validatesAndNormalizesBeforeAnyDatabaseCall() {
        var request = new OrderRequestValidator.Request(null, " ", "1", "somewhere", "1", null, null,
                "2027-02-30", "99", "10", null, 1, false, null);
        var error = assertThrows(ApiValidationException.class, () -> service.confirm(GUEST, null, request));
        assertEquals(List.of("Idempotency-Key", "quoteHash", "recipientName", "postalCode", "shipAddress",
                "shipPhone", "contactEmail", "shippingMethodCode", "deliveryDate", "deliverySlotCode",
                "paymentToken", "pointUsed", "termsAgreed", "termsVersion"),
                error.fields().stream().map(f -> f.name()).toList());
        assertTrue(calls.isEmpty());
        var input = validator.validate(GUEST, KEY, request("10", "mock-success"), NOW);
        assertEquals("1000001", input.shipping().postalCode());
        assertEquals("0300000000", input.shipping().shipPhone());
    }

    @Test
    void authorizedOnlyOnceAfterReservationAndCacheEvictionAfterCommit() {
        gateway.result = new PaymentGateway.Result(PaymentGateway.Status.AUTHORIZED, "transaction", NOW.plusSeconds(3600), null);
        assertEquals("20", service.confirm(GUEST, KEY, request("10", "mock-success")).statusCode());
        assertEquals(List.of("lookup", "prepare", "authorize", "complete", "evict"), calls);
        calls.clear();
        assertEquals(NO, service.confirm(GUEST, KEY, request("10", "mock-success")).orderNo());
        assertEquals(List.of("lookup"), calls);
    }

    @Test
    void declineCancelsAndTimeoutRetainsReservation() {
        gateway.result = new PaymentGateway.Result(PaymentGateway.Status.DECLINED, null, null, null);
        assertEquals("E2001", assertThrows(BusinessException.class,
                () -> service.confirm(GUEST, KEY, request("10", "mock-decline"))).code());
        assertEquals(List.of("lookup", "prepare", "authorize", "cancel"), calls);
        calls.clear();
        transactions.saved = null;
        gateway.result = new PaymentGateway.Result(PaymentGateway.Status.UNKNOWN, null, null, null);
        var result = service.confirm(GUEST, KEY, request("10", "mock-timeout"));
        assertEquals("10", result.statusCode());
        assertNull(result.nextActionUrl());
        assertEquals(List.of("lookup", "prepare", "authorize", "current"), calls);
        calls.clear();
        assertEquals("E2003", assertThrows(BusinessException.class,
                () -> service.confirm(GUEST, KEY, request("10", "mock-timeout"))).code());
        assertEquals(List.of("lookup"), calls);
    }

    @Test
    void challengeReplaysByInquiryAndZeroAmountNeverCallsGateway() {
        gateway.result = new PaymentGateway.Result(PaymentGateway.Status.CHALLENGE, "transaction", null,
                "https://example.invalid/challenge");
        assertEquals(gateway.result.nextActionUrl(), service.confirm(GUEST, KEY, request("10", "mock-challenge")).nextActionUrl());
        assertEquals(List.of("lookup", "prepare", "authorize", "challenge"), calls);
        calls.clear();
        assertEquals(gateway.result.nextActionUrl(), service.confirm(GUEST, KEY, request("10", "mock-challenge")).nextActionUrl());
        assertEquals(List.of("lookup", "inquiry"), calls);
        calls.clear();
        transactions.saved = null;
        transactions.total = 0;
        assertEquals(0, service.confirm(GUEST, KEY, request("20", null)).payTotal());
        assertEquals(List.of("lookup", "prepare", "complete", "evict"), calls);
    }

    @Test
    void disabledMockReturnsUnavailableAndCannotAuthorize() {
        var disabled = new MockPaymentGateway(false, new PaymentCircuitBreaker());
        assertFalse(disabled.available());
        assertEquals(PaymentGateway.Status.UNAVAILABLE,
                disabled.authorize(NO, 550, "mock-success", NO + "-auth", NOW).status());
    }

    private class StubTransactions extends OrderConfirmationTransactions {
        private State saved;
        private int total = 550;
        StubTransactions() { super(null, null, null, null, null, null, null, null, null, null, null, null); }

        @Override public Optional<State> lookup(CartOwner owner, String key, String email) {
            calls.add("lookup");
            assertEquals(GUEST, owner);
            assertEquals(KEY, key);
            assertEquals(EMAIL, email);
            return Optional.ofNullable(saved);
        }
        @Override public Prepared prepare(CartOwner owner, Input input, Instant now) {
            calls.add("prepare");
            saved = state("10", total, total == 0 ? "40" : "10");
            return new Prepared(saved, true);
        }
        @Override public State complete(long id, PaymentGateway.Result result, String actor, Instant now) {
            calls.add("complete");
            saved = state("20", total, total == 0 ? "40" : "20");
            return saved;
        }
        @Override public State cancel(long id, String reason, String actor, Instant now) {
            calls.add("cancel");
            saved = state("90", total, "30");
            return saved;
        }
        @Override public State challenge(long id, PaymentGateway.Result result, String actor, Instant now) {
            calls.add("challenge");
            saved = state("10", total, "15");
            return saved;
        }
        @Override public State current(long id) {
            calls.add("current");
            return saved;
        }
    }

    private class StubGateway implements PaymentGateway {
        private Result result;
        @Override public boolean available() { return true; }
        @Override public Result authorize(String orderNo, int amount, String token, String key, Instant now) {
            calls.add("authorize");
            assertEquals(NO, orderNo);
            assertEquals(NO + "-auth", key);
            assertEquals(550, amount);
            return result;
        }
        @Override public Result lookupChallenge(String transactionId) {
            calls.add("inquiry");
            assertEquals("transaction", transactionId);
            return result;
        }
    }

    private static State state(String status, int total, String paymentStatus) {
        return new State(1, NO, status, total, paymentStatus, "transaction");
    }

    private static OrderRequestValidator.Request request(String method, String token) {
        return new OrderRequestValidator.Request("hash", " Test ", "１００－０００１", "東京都千代田区",
                "０３-００００-００００", EMAIL, "10", null, "00", method, token, 0, true, "v1");
    }
}
