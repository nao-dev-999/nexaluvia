package com.nexaluvia.core.service.cart;

import com.nexaluvia.core.entity.Cart;
import com.nexaluvia.core.entity.CartItem;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.CartCatalogRepository;
import com.nexaluvia.core.repository.CartItemRepository;
import com.nexaluvia.core.repository.CartRepository;
import com.nexaluvia.core.repository.PriceRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;

/** Parent-row locking serializes all mutations, including parallel first-member-cart creation. */
public class CartMutationService {
    public record Mutation(UUID cartId, boolean newGuestCart) {}

    private final CartRepository carts;
    private final CartItemRepository items;
    private final CartCatalogRepository catalog;
    private final PriceRepository prices;
    private final CartReadService reader;

    public CartMutationService(CartRepository carts, CartItemRepository items,
            CartCatalogRepository catalog, PriceRepository prices, CartReadService reader) {
        this.carts = carts;
        this.items = items;
        this.catalog = catalog;
        this.prices = prices;
        this.reader = reader;
    }

    @Transactional
    public Mutation add(CartOwner owner, String code, int quantity, Instant now) {
        var sku = catalog.findByCode(code).filter(CartCatalogRepository.CatalogRow::getSelling)
                .orElseThrow(() -> new BusinessException("E1003"));
        Integer amount = CartPrices.current(prices.findCurrent(List.of(sku.getSkuId()), now), now);
        if (amount == null) throw new BusinessException("E1003");
        var existing = lock(owner);
        boolean newGuest = existing.isEmpty() && owner.memberId() == null;
        Cart cart = existing.orElseGet(() -> createAndLock(owner, now));
        var id = cart.getCartId();
        requireEditable(cart);
        var item = items.findByCartIdAndSkuId(id, sku.getSkuId());
        int newQty = item.map(CartItem::getQuantity).orElse(0) + quantity;
        checkQuantity(newQty, sku.getMaxQty());
        if (item.isPresent()) item.get().addQuantity(newQty, amount);
        else items.save(new CartItem(id, sku.getSkuId(), newQty, amount));
        carts.touch(id, now, owner.actor());
        return new Mutation(id, newGuest);
    }

    @Transactional
    public Mutation change(CartOwner owner, long itemId, int quantity, Instant now) {
        var cart = lock(owner).orElseThrow(CartMutationService::notFound);
        requireEditable(cart);
        var item = items.findByCartIdAndCartItemId(cart.getCartId(), itemId).orElseThrow(CartMutationService::notFound);
        var sku = catalog.findCartCatalog(List.of(item.getSkuId())).getFirst();
        checkQuantity(quantity, sku.getMaxQty());
        item.changeQuantity(quantity);
        carts.touch(cart.getCartId(), now, owner.actor());
        return new Mutation(cart.getCartId(), false);
    }

    @Transactional
    public Mutation delete(CartOwner owner, long itemId, Instant now) {
        var cart = lock(owner).orElseThrow(CartMutationService::notFound);
        requireEditable(cart);
        var item = items.findByCartIdAndCartItemId(cart.getCartId(), itemId).orElseThrow(CartMutationService::notFound);
        item.remove(owner.actor(), now);
        carts.touch(cart.getCartId(), now, owner.actor());
        return new Mutation(cart.getCartId(), false);
    }

    @Transactional
    public Mutation applyCoupon(CartOwner owner, String couponCode, Instant now) {
        if (owner.memberId() == null) throw new BusinessException("E0002");
        Cart cart = lock(owner).orElseThrow(CartMutationService::notFound);
        requireEditable(cart);
        // Hold the parent cart lock through validation and update. Never reserve coupon usage here.
        Long couponId = couponCode == null ? null : reader.validateCouponApplication(owner, couponCode, now);
        carts.updateCoupon(cart.getCartId(), couponId, now, owner.actor());
        return new Mutation(cart.getCartId(), false);
    }

    private void requireEditable(Cart cart) {
        if (carts.hasPendingOrder(cart.getCartId())) throw new BusinessException("E2003");
    }

    private Optional<Cart> lock(CartOwner owner) {
        if (owner.memberId() != null) return carts.lockMember(owner.memberId());
        if (owner.guestCartId() != null) return carts.lockGuest(owner.guestCartId());
        return Optional.empty();
    }

    private Cart createAndLock(CartOwner owner, Instant now) {
        UUID id = UUID.randomUUID();
        carts.createCart(id, owner.memberId(), now, owner.actor());
        // A competing member insert may win. Read and lock the actual winner, never trust the generated ID.
        return (owner.memberId() == null ? carts.lockGuest(id) : carts.lockMember(owner.memberId()))
                .orElseThrow(() -> new BusinessException("E0008"));
    }

    private static void checkQuantity(int quantity, int maxQty) {
        if (quantity > Math.min(99, maxQty)) throw new BusinessException("E1005");
    }

    private static BusinessException notFound() { return new BusinessException("E0004"); }
}
