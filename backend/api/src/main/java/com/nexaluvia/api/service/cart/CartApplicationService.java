package com.nexaluvia.api.service.cart;

import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.service.cart.CartMutationService;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.cart.CartReadService;
import com.nexaluvia.core.service.cart.CartSnapshot;
import com.nexaluvia.core.service.cart.CartView;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** Cache IO occurs outside the database transaction; mutation commit precedes eviction. */
@Service
@Profile("database")
public class CartApplicationService {
    public record Result(CartView cart, boolean newGuestCart) {}

    private final CartReadService reader;
    private final CartMutationService writer;
    private final CartCache cache;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public CartApplicationService(CartReadService reader, CartMutationService writer, CartCache cache) {
        this(reader, writer, cache, Clock.systemUTC());
    }

    CartApplicationService(CartReadService reader, CartMutationService writer, CartCache cache, Clock clock) {
        this.reader = reader;
        this.writer = writer;
        this.cache = cache;
        this.clock = clock;
    }

    public CartView get(CartOwner owner) {
        return get(owner, clock.instant());
    }

    public CartView get(CartOwner owner, Instant now) {
        if (owner.memberId() == null && owner.guestCartId() == null) return CartView.empty();
        var header = reader.header(owner);
        if (header.isEmpty()) return CartView.empty();
        var cached = cache.get(owner).filter(snapshot -> sameVersion(snapshot, header.get()));
        return cached.or(() -> load(owner)).map(snapshot -> reader.display(owner, snapshot, now))
                .orElseGet(CartView::empty);
    }

    private static boolean sameVersion(CartSnapshot snapshot, CartReadService.Header header) {
        return header.cartId().equals(snapshot.cartId()) && header.version() == snapshot.version()
                && java.util.Objects.equals(header.couponId(), snapshot.couponId());
    }

    private Optional<CartSnapshot> load(CartOwner owner) {
        var snapshot = reader.snapshot(owner);
        snapshot.ifPresent(value -> cache.put(owner, value));
        return snapshot;
    }

    public Result add(CartOwner owner, String code, int quantity) {
        Instant now = clock.instant();
        return mutate(owner, now, () -> writer.add(owner, code, quantity, now));
    }

    public Result change(CartOwner owner, long itemId, int quantity) {
        Instant now = clock.instant();
        return mutate(owner, now, () -> writer.change(owner, itemId, quantity, now));
    }

    public Result delete(CartOwner owner, long itemId) {
        Instant now = clock.instant();
        return mutate(owner, now, () -> writer.delete(owner, itemId, now));
    }

    public Result applyCoupon(CartOwner owner, String couponCode) {
        Instant now = clock.instant();
        return mutate(owner, now, () -> writer.applyCoupon(owner, couponCode, now));
    }

    private Result mutate(CartOwner owner, Instant now, Supplier<CartMutationService.Mutation> work) {
        var mutation = OperationAuditContext.asActor(owner.actor(), now, work);
        var actualOwner = new CartOwner(owner.memberId(), mutation.cartId());
        cache.invalidate(actualOwner);
        // New guest cart is never associated with a caller-supplied unknown UUID.
        var view = load(actualOwner).map(snapshot -> reader.display(actualOwner, snapshot, now))
                .orElseGet(CartView::empty);
        return new Result(view, mutation.newGuestCart());
    }
}
