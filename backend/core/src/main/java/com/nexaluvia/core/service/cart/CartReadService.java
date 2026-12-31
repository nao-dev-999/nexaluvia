package com.nexaluvia.core.service.cart;

import com.nexaluvia.core.entity.Cart;
import com.nexaluvia.core.entity.Inventory;
import com.nexaluvia.core.entity.Price;
import com.nexaluvia.core.entity.ProductImage;
import com.nexaluvia.core.repository.CartCatalogRepository;
import com.nexaluvia.core.repository.CartRepository;
import com.nexaluvia.core.repository.CouponRepository;
import com.nexaluvia.core.repository.InventoryRepository;
import com.nexaluvia.core.repository.PriceRepository;
import com.nexaluvia.core.repository.ProductImageRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

/** Cart snapshots and display values are read on the writer, never on the lagging reader. */
public class CartReadService {
    public record Header(UUID cartId, Long couponId, int version) {}

    private final CartRepository carts;
    private final CartCatalogRepository catalog;
    private final ProductImageRepository images;
    private final PriceRepository prices;
    private final InventoryRepository inventories;
    private final CouponRepository coupons;

    public CartReadService(CartRepository carts, CartCatalogRepository catalog,
            ProductImageRepository images, PriceRepository prices, InventoryRepository inventories,
            CouponRepository coupons) {
        this.carts = carts;
        this.catalog = catalog;
        this.images = images;
        this.prices = prices;
        this.inventories = inventories;
        this.coupons = coupons;
    }

    @Transactional(readOnly = true)
    public Optional<Header> header(CartOwner owner) {
        return find(owner).map(c -> new Header(c.getCartId(), c.getCouponId(), c.getVersion()));
    }

    @Transactional(readOnly = true)
    public Optional<CartSnapshot> snapshot(CartOwner owner) {
        // One statement gives the header and all quantities the same READ COMMITTED snapshot.
        List<CartRepository.SnapshotRow> rows = owner.memberId() != null ? carts.snapshotMember(owner.memberId())
                : owner.guestCartId() == null ? List.of() : carts.snapshotGuest(owner.guestCartId());
        if (rows.isEmpty()) return Optional.empty();
        var first = rows.getFirst();
        return Optional.of(new CartSnapshot(first.getCartId(), first.getCouponId(), first.getVersion(),
                rows.stream().filter(r -> r.getItemId() != null)
                        .map(r -> new CartSnapshot.Item(r.getItemId(), r.getSkuId(), r.getQuantity())).toList()));
    }

    private Optional<Cart> find(CartOwner owner) {
        if (owner.memberId() != null) return carts.findByMemberId(owner.memberId());
        if (owner.guestCartId() != null) return carts.findByCartIdAndMemberIdIsNull(owner.guestCartId());
        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public CartView display(CartOwner owner, CartSnapshot snapshot, Instant now) {
        var lines = new ArrayList<CouponPolicy.Line>();
        List<CartView.Item> views = views(snapshot, now, lines);
        long total = lines.stream().mapToLong(CouponPolicy.Line::amount).reduce(0L, Math::addExact);
        var discount = discount(owner, snapshot, now, total, lines);
        return new CartView(snapshot.cartId(), views, total, discount.amount(), discount.code(), discount.errorCode());
    }

    private List<CartView.Item> views(CartSnapshot snapshot, Instant now, List<CouponPolicy.Line> lines) {
        if (snapshot.items().isEmpty()) return List.of();
        var ids = snapshot.items().stream().map(CartSnapshot.Item::skuId).distinct().toList();
        var products = catalog.findCartCatalog(ids).stream().collect(Collectors.toMap(
                CartCatalogRepository.CatalogRow::getSkuId, Function.identity()));
        var productIds = products.values().stream().map(CartCatalogRepository.CatalogRow::getProductId).distinct().toList();
        Map<Long, String> imageKeys = images.findByProductIdInOrderBySortNoAscImageIdAsc(productIds).stream()
                .collect(Collectors.toMap(ProductImage::getProductId, ProductImage::getS3Key, (first, later) -> first));
        var priceMap = prices.findCurrent(ids, now).stream().collect(Collectors.groupingBy(Price::getSkuId));
        var stock = inventories.findBySkuIdIn(ids).stream().collect(Collectors.toMap(Inventory::getSkuId, Function.identity()));
        return snapshot.items().stream().map(item -> {
            var product = products.get(item.skuId());
            if (product == null) throw new IllegalStateException("Cart references missing catalog row");
            Integer amount = CartPrices.current(priceMap.getOrDefault(item.skuId(), List.of()), now);
            String error = unavailable(product, amount, item.quantity(), stock.get(item.skuId()));
            if (error == null) lines.add(new CouponPolicy.Line(product.getProductId(), (long) amount * item.quantity()));
            return new CartView.Item(item.cartItemId(), product.getSkuCode(), product.getName(),
                    imageKeys.get(product.getProductId()), product.getColor(), product.getSize(), amount == null ? 0 : amount,
                    item.quantity(), error == null, error, product.getReturnable());
        }).toList();
    }

    static String unavailable(CartCatalogRepository.CatalogRow product, Integer amount, int quantity, Inventory stock) {
        if (!product.getSelling() || amount == null) return "E1003";
        if (quantity > product.getMaxQty()) return "E1005";
        if (stock == null || (long) stock.getStockQty() - stock.getAllocatedQty() < quantity) return "E1001";
        return null;
    }

    private CouponPolicy.Discount discount(CartOwner owner, CartSnapshot snapshot, Instant now, long total,
            List<CouponPolicy.Line> lines) {
        if (owner.memberId() == null || snapshot.couponId() == null) return CouponPolicy.Discount.none();
        long id = snapshot.couponId();
        var coupon = coupons.findByCouponId(id).orElse(null);
        if (coupon == null) return CouponPolicy.evaluate(null, now, total, lines);
        var conditions = new CouponPolicy.Conditions(coupon.getCouponCode(),
                coupon.isActive() && coupon.getDeletedAt() == null, coupon.getStartAt(), coupon.getEndAt(),
                coupon.getMinAmount(), coupon.getUsageLimit(), coupon.getUsedCount(),
                coupons.alreadyUsed(id, owner.memberId()), coupon.getDiscountCode(), coupon.getDiscountValue(),
                Set.copyOf(coupons.excludedProductIds(id)));
        return CouponPolicy.evaluate(conditions, now, total, lines);
    }
}
