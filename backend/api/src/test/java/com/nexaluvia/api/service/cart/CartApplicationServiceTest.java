package com.nexaluvia.api.service.cart;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.service.cart.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CartApplicationServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private final CartOwner owner = new CartOwner(42L, null);
    private final List<String> calls = new ArrayList<>();
    private final StubReader reader = new StubReader();
    private final StubCache cache = new StubCache();
    private final CartMutationService writer = new CartMutationService(null, null, null, null, reader) {
        @Override public Mutation applyCoupon(CartOwner owner, String code, Instant now) {
            calls.add("write-coupon");
            if ("INVALID".equals(code)) throw new com.nexaluvia.core.exception.BusinessException("E3001");
            return new Mutation(ID, false);
        }
        @Override public Mutation add(CartOwner owner, String code, int qty, Instant now) {
            calls.add("write");
            return new Mutation(ID, true);
        }
    };
    private final CartApplicationService service = new CartApplicationService(reader, writer, cache,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test void matchesCacheVersionAndRecalculatesDisplay() {
        cache.cached = snapshot(2);
        assertEquals(CartView.empty(), service.get(owner));
        assertEquals(List.of("header", "get", "display:2"), calls);
    }

    @Test void staleCacheOrWrongOwnerCannotBeReturned() {
        cache.cached = snapshot(1);
        assertEquals(CartView.empty(), service.get(owner));
        assertEquals(List.of("header", "get", "snapshot", "put:2", "display:2"), calls);
        calls.clear();
        reader.exists = false;
        assertEquals(CartView.empty(), service.get(new CartOwner(null, ID)));
        assertEquals(List.of("header"), calls);
    }

    @Test void mutationEvictsOnlyAfterWriterReturnsAndUsesGeneratedGuestId() {
        var guest = new CartOwner(null, null);
        var actual = new CartOwner(null, ID);
        reader.view = new CartView(ID, List.of(), 0, 0, null, null);
        assertEquals(new CartApplicationService.Result(reader.view, true), service.add(guest, "SKU", 2));
        assertEquals(List.of("write", "invalidate", "snapshot", "put:2", "display:2"), calls);
        assertEquals(actual, cache.lastOwner);
    }

    @Test void couponInvalidatesOnlyAfterSuccessfulMutation() {
        service.applyCoupon(owner, "WINTER10");
        assertEquals(List.of("write-coupon", "invalidate", "snapshot", "put:2", "display:2"), calls);
        assertEquals(owner.memberId(), cache.lastOwner.memberId());
        calls.clear();
        assertThrows(com.nexaluvia.core.exception.BusinessException.class,
                () -> service.applyCoupon(owner, "INVALID"));
        assertEquals(List.of("write-coupon"), calls);
    }

    private final class StubReader extends CartReadService {
        boolean exists = true;
        CartView view = CartView.empty();
        StubReader() { super(null, null, null, null, null, null); }
        @Override public Optional<Header> header(CartOwner owner) {
            calls.add("header");
            return exists ? Optional.of(new Header(ID, null, 2)) : Optional.empty();
        }
        @Override public Optional<CartSnapshot> snapshot(CartOwner owner) {
            calls.add("snapshot");
            return Optional.of(CartApplicationServiceTest.snapshot(2));
        }
        @Override public CartView display(CartOwner owner, CartSnapshot snapshot, Instant now) {
            calls.add("display:" + snapshot.version());
            assertEquals(NOW, now);
            return view;
        }
    }

    private final class StubCache extends CartCache {
        CartSnapshot cached;
        CartOwner lastOwner;
        StubCache() { super(null, null); }
        @Override public Optional<CartSnapshot> get(CartOwner owner) {
            calls.add("get");
            return Optional.ofNullable(cached);
        }
        @Override public void put(CartOwner owner, CartSnapshot value) {
            calls.add("put:" + value.version());
            lastOwner = owner;
        }
        @Override public void invalidate(CartOwner owner) {
            calls.add("invalidate");
            lastOwner = owner;
        }
    }

    private static CartSnapshot snapshot(int version) {
        return new CartSnapshot(ID, null, version, List.of(new CartSnapshot.Item(1, 2, 1)));
    }
}
