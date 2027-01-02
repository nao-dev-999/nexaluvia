package com.nexaluvia.core.service.cart;

import com.nexaluvia.core.entity.Cart;
import com.nexaluvia.core.entity.Coupon;
import com.nexaluvia.core.entity.Inventory;
import com.nexaluvia.core.entity.Price;
import com.nexaluvia.core.entity.ProductImage;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.CartCatalogRepository;
import com.nexaluvia.core.repository.CartRepository;
import com.nexaluvia.core.repository.CouponRepository;
import com.nexaluvia.core.repository.InventoryRepository;
import com.nexaluvia.core.repository.PriceRepository;
import com.nexaluvia.core.repository.ProductImageRepository;
import java.time.Instant;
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
    private record PricedLine(CartSnapshot.Item item, CartCatalogRepository.CatalogRow product,
            Integer amount, String error) {}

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
        return snapshotFrom(snapshotRows(owner));
    }

    private List<CartRepository.SnapshotRow> snapshotRows(CartOwner owner) {
        // Header, quantities and original prices share one READ COMMITTED statement snapshot.
        if (owner.memberId() != null) return carts.snapshotMember(owner.memberId());
        return owner.guestCartId() == null ? List.of() : carts.snapshotGuest(owner.guestCartId());
    }

    private static Optional<CartSnapshot> snapshotFrom(List<CartRepository.SnapshotRow> rows) {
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
        var priced = pricedLines(snapshot, now);
        var lines = purchasable(priced);
        long total = total(lines);
        var discount = discount(owner, snapshot, now, total, lines, CouponPolicy.Purpose.DISPLAY);
        return new CartView(snapshot.cartId(), views(priced), total, discount.amount(), discount.code(),
                discount.errorCode());
    }

    /** Called under the parent cart lock by AP0012, before changing anything. */
    @Transactional(readOnly = true)
    public long validateCouponApplication(CartOwner owner, String code, Instant now) {
        if (owner.memberId() == null) throw new BusinessException("E0002");
        var snapshot = snapshot(owner).orElseThrow(() -> new BusinessException("E0004"));
        var coupon = coupons.findByCouponCodeAndDeletedAtIsNull(code)
                .orElseThrow(() -> new BusinessException("E3001"));
        var lines = purchasable(pricedLines(snapshot, now));
        var result = evaluate(coupon, owner.memberId(), now, total(lines), lines, CouponPolicy.Purpose.APPLY);
        requireValidCoupon(result);
        return coupon.getCouponId();
    }

    /** Strict, fresh checkout inputs for AP0013 and the later AP0015. Never reads Redis or reserves stock. */
    @Transactional(readOnly = true)
    public CheckoutCart checkout(CartOwner owner, Instant now) {
        return checkout(owner, now, true);
    }

    /** Confirmation performs the stock check in an atomic conditional UPDATE after quote validation. */
    @Transactional(readOnly = true)
    public CheckoutCart confirmation(CartOwner owner, Instant now) {
        return checkout(owner, now, false);
    }

    private CheckoutCart checkout(CartOwner owner, Instant now, boolean checkStock) {
        var rows = snapshotRows(owner);
        var snapshot = snapshotFrom(rows).filter(s -> !s.items().isEmpty())
                .orElseThrow(() -> new BusinessException("E1004"));
        var priced = pricedLines(snapshot, now);
        if (!checkStock) {
            priced = priced.stream().map(line -> "E1001".equals(line.error())
                    ? new PricedLine(line.item(), line.product(), line.amount(), null) : line).toList();
        }
        requirePurchasable(priced);
        var lines = purchasable(priced);
        long total = total(lines);
        var discount = discount(owner, snapshot, now, total, lines, CouponPolicy.Purpose.CHECKOUT);
        requireValidCoupon(discount);
        var previousPrices = rows.stream().collect(Collectors.toMap(CartRepository.SnapshotRow::getItemId,
                CartRepository.SnapshotRow::getPriceWhenAdded));
        Set<Long> excluded = checkStock || snapshot.couponId() == null ? Set.of()
                : Set.copyOf(coupons.excludedProductIds(snapshot.couponId()));
        var checkoutLines = priced.stream().map(line -> new CheckoutCart.Line(line.item().skuId(),
                line.item().quantity(), line.amount(), line.product().getSkuCode(), line.product().getName(),
                previousPrices.get(line.item().cartItemId()), line.item().cartItemId(),
                Boolean.TRUE.equals(line.product().getReturnable()), !excluded.contains(line.product().getProductId()),
                line.product().getColor(), line.product().getSize())).toList();
        return new CheckoutCart(checkoutLines, total, discount.amount(), snapshot.cartId(), snapshot.couponId());
    }

    private static void requirePurchasable(List<PricedLine> priced) {
        // AP0015 checks sale/quantity before AP0013's stock check.
        for (String error : List.of("E1003", "E1005", "E1001")) {
            if (priced.stream().anyMatch(line -> error.equals(line.error()))) throw new BusinessException(error);
        }
    }

    private static void requireValidCoupon(CouponPolicy.Discount discount) {
        if (discount.errorCode() != null) throw new BusinessException(discount.errorCode());
    }

    private List<PricedLine> pricedLines(CartSnapshot snapshot, Instant now) {
        if (snapshot.items().isEmpty()) return List.of();
        var ids = snapshot.items().stream().map(CartSnapshot.Item::skuId).distinct().toList();
        var products = catalog.findCartCatalog(ids).stream().collect(Collectors.toMap(
                CartCatalogRepository.CatalogRow::getSkuId, Function.identity()));
        var priceMap = prices.findCurrent(ids, now).stream().collect(Collectors.groupingBy(Price::getSkuId));
        var stock = inventories.findBySkuIdIn(ids).stream().collect(Collectors.toMap(Inventory::getSkuId, Function.identity()));
        return snapshot.items().stream().map(item -> {
            var product = products.get(item.skuId());
            Integer amount = CartPrices.current(priceMap.getOrDefault(item.skuId(), List.of()), now);
            String error = unavailable(product, amount, item.quantity(), stock.get(item.skuId()));
            return new PricedLine(item, product, amount, error);
        }).toList();
    }

    private List<CartView.Item> views(List<PricedLine> priced) {
        if (priced.isEmpty()) return List.of();
        if (priced.stream().anyMatch(line -> line.product() == null)) {
            throw new IllegalStateException("Cart references missing catalog row");
        }
        var productIds = priced.stream().map(line -> line.product().getProductId()).distinct().toList();
        Map<Long, String> imageKeys = images.findByProductIdInOrderBySortNoAscImageIdAsc(productIds).stream()
                .collect(Collectors.toMap(ProductImage::getProductId, ProductImage::getS3Key, (first, later) -> first));
        return priced.stream().map(line -> {
            var product = line.product();
            var item = line.item();
            return new CartView.Item(item.cartItemId(), product.getSkuCode(), product.getName(),
                    imageKeys.get(product.getProductId()), product.getColor(), product.getSize(),
                    line.amount() == null ? 0 : line.amount(), item.quantity(), line.error() == null, line.error(),
                    product.getReturnable());
        }).toList();
    }

    private static List<CouponPolicy.Line> purchasable(List<PricedLine> priced) {
        return priced.stream().filter(line -> line.error() == null).map(line -> new CouponPolicy.Line(
                line.product().getProductId(), (long) line.amount() * line.item().quantity())).toList();
    }

    private static long total(List<CouponPolicy.Line> lines) {
        return lines.stream().mapToLong(CouponPolicy.Line::amount).reduce(0L, Math::addExact);
    }

    static String unavailable(CartCatalogRepository.CatalogRow product, Integer amount, int quantity, Inventory stock) {
        if (product == null || !product.getSelling() || amount == null) return "E1003";
        if (quantity > product.getMaxQty()) return "E1005";
        if (stock == null || (long) stock.getStockQty() - stock.getAllocatedQty() < quantity) return "E1001";
        return null;
    }

    private CouponPolicy.Discount discount(CartOwner owner, CartSnapshot snapshot, Instant now, long total,
            List<CouponPolicy.Line> lines, CouponPolicy.Purpose purpose) {
        if (snapshot.couponId() == null) return CouponPolicy.Discount.none();
        if (owner.memberId() == null) {
            return purpose == CouponPolicy.Purpose.CHECKOUT
                    ? CouponPolicy.evaluate(null, now, total, lines, purpose) : CouponPolicy.Discount.none();
        }
        var coupon = coupons.findByCouponId(snapshot.couponId()).orElse(null);
        return evaluate(coupon, owner.memberId(), now, total, lines, purpose);
    }

    private CouponPolicy.Discount evaluate(Coupon coupon, long memberId, Instant now, long total,
            List<CouponPolicy.Line> lines, CouponPolicy.Purpose purpose) {
        if (coupon == null) return CouponPolicy.evaluate(null, now, total, lines, purpose);
        long id = coupon.getCouponId();
        var conditions = new CouponPolicy.Conditions(coupon.getCouponCode(),
                coupon.isActive() && coupon.getDeletedAt() == null, coupon.getStartAt(), coupon.getEndAt(),
                coupon.getMinAmount(), coupon.getUsageLimit(), coupon.getUsedCount(),
                coupons.alreadyUsed(id, memberId), coupon.getDiscountCode(), coupon.getDiscountValue(),
                Set.copyOf(coupons.excludedProductIds(id)));
        return CouponPolicy.evaluate(conditions, now, total, lines, purpose);
    }
}
