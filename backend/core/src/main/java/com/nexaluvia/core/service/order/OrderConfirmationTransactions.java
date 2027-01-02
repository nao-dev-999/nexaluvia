package com.nexaluvia.core.service.order;

import com.nexaluvia.core.client.payment.PaymentGateway;
import com.nexaluvia.core.constant.MailTemplateCode;
import com.nexaluvia.core.entity.Cart;
import com.nexaluvia.core.entity.CustomerOrder;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.CartRepository;
import com.nexaluvia.core.repository.CouponRepository;
import com.nexaluvia.core.repository.CustomerOrderRepository;
import com.nexaluvia.core.repository.InventoryRepository;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.repository.OrderDetailsRepository;
import com.nexaluvia.core.service.MailQueueService;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.cart.CartReadService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** All order DB writes, with external payment calls deliberately performed by the caller after commit. */
public class OrderConfirmationTransactions {
    public record Input(String key, String quoteHash, CustomerOrder.Shipping shipping, String contactEmail,
            String methodCode, int points, String termsVersion) {}

    public record State(long orderId, String orderNo, String statusCode, int payTotal,
            String paymentStatus, String transactionId) {}
    public record Prepared(State state, boolean created) {}
    public record Result(String orderNo, String statusCode, int payTotal, String nextActionUrl) {}

    private final CustomerOrderRepository orders;
    private final OrderDetailsRepository details;
    private final CartRepository carts;
    private final CartReadService cartReader;
    private final MemberRepository members;
    private final InventoryRepository inventory;
    private final CouponRepository coupons;
    private final PointReservationService points;
    private final CheckoutPricing pricing;
    private final OrderPolicy policy;
    private final MailQueueService mail;
    private final JsonMapper mapper;

    public OrderConfirmationTransactions(CustomerOrderRepository orders, OrderDetailsRepository details,
            CartRepository carts, CartReadService cartReader, MemberRepository members, InventoryRepository inventory,
            CouponRepository coupons, PointReservationService points, CheckoutPricing pricing, OrderPolicy policy,
            MailQueueService mail, JsonMapper mapper) {
        this.orders = orders;
        this.details = details;
        this.carts = carts;
        this.cartReader = cartReader;
        this.members = members;
        this.inventory = inventory;
        this.coupons = coupons;
        this.points = points;
        this.pricing = pricing;
        this.policy = policy;
        this.mail = mail;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Optional<State> lookup(CartOwner owner, String key, String email) {
        return orders.findByIdempotencyKey(key).map(order -> ownedState(order, owner, email));
    }

    @Transactional
    public Prepared prepare(CartOwner owner, Input input, Instant now) {
        var existing = lookup(owner, input.key(), input.contactEmail());
        if (existing.isPresent()) return new Prepared(existing.get(), false);
        Optional<Cart> locked = owner.memberId() != null ? carts.lockMember(owner.memberId())
                : owner.guestCartId() == null ? Optional.empty() : carts.lockGuest(owner.guestCartId());
        // In READ COMMITTED, concurrent same-key confirmation may have committed while we waited for the cart.
        existing = lookup(owner, input.key(), input.contactEmail());
        if (existing.isPresent()) return new Prepared(existing.get(), false);
        var cart = locked.orElseThrow(() -> new BusinessException("E1004"));
        if (carts.hasPendingOrder(cart.getCartId())) throw new BusinessException("E2003");
        var fresh = cartReader.confirmation(owner, now);
        String email = input.contactEmail();
        int balance = 0;
        if (owner.memberId() != null) {
            // Do not acquire the member lock before inventory/coupon: all reservations use the same lock order.
            var member = members.findById(owner.memberId()).orElseThrow(() -> new BusinessException("E0002"));
            email = member.getEmail();
            balance = member.getPointBalance();
        }
        var quote = pricing.quote(fresh, input.shipping().postalCode(), input.points(), balance);
        if (!quote.quoteHash().equals(input.quoteHash())
                || !(quote.payTotal() == 0 ? "20" : "10").equals(input.methodCode())) {
            throw new BusinessException("E1002");
        }
        if (quote.payTotal() > 999_999_999L) throw new BusinessException("E0007");
        var allocations = OrderAllocation.allocate(fresh, quote.couponDiscount(), quote.pointUsed());
        var amounts = new CustomerOrder.Amounts(Math.toIntExact(quote.itemTotal()), Math.toIntExact(quote.couponDiscount()),
                quote.shippingFee(), Math.toIntExact(quote.pointUsed()), Math.toIntExact(quote.payTotal()),
                Math.toIntExact(quote.taxTotal()));
        String actor = owner.actor();
        for (var line : fresh.items().stream().sorted(Comparator.comparingLong(l -> l.skuId())).toList()) {
            if (inventory.reserve(line.skuId(), line.quantity(), now, actor) != 1) throw new BusinessException("E1001");
        }
        if (fresh.couponId() != null && coupons.reserveUse(fresh.couponId(), now, actor) != 1) {
            throw new BusinessException("E3003");
        }
        var usage = amounts.pointUsed() == 0 ? java.util.List.<PointReservationService.Usage>of()
                : points.reserve(owner.memberId(), amounts.pointUsed(), now, actor);
        var order = orders.saveAndFlush(new CustomerOrder(OrderNumber.create(now, orders.nextOrderSequence()),
                owner.memberId(), email, input.key(), cart.getCartId(), now, input.termsVersion(), input.shipping(), amounts));
        long id = order.getOrderId();
        for (var allocation : allocations) {
            var line = allocation.line();
            details.insertItem(id, new OrderDetailsRepository.ItemSnapshot(line.skuId(), line.productName(),
                    line.amount(), pricing.taxRate(), line.quantity(), allocation.couponAllocated(),
                    allocation.pointAllocated(), line.returnable()), actor, now);
        }
        details.insertPayment(id, input.methodCode(), amounts.payTotal(), actor, now);
        if (fresh.couponId() != null) details.insertCouponUse(id, fresh.couponId(), owner.memberId(),
                amounts.couponDiscount(), actor, now);
        if (!usage.isEmpty()) points.recordUsage(owner.memberId(), id, usage);
        details.statusLog(id, null, "10", null, actor, now);
        return new Prepared(state(order), true);
    }

    @Transactional
    public State challenge(long id, PaymentGateway.Result result, String actor, Instant now) {
        var order = lock(id);
        if ("10".equals(order.getStatusCode())) {
            details.updatePayment(id, "15", result.transactionId(), now, null, actor);
        }
        return state(order);
    }

    @Transactional
    public State complete(long id, PaymentGateway.Result authorization, String actor, Instant now) {
        var order = lock(id);
        if (!"10".equals(order.getStatusCode())) return state(order);
        // Before changing state or deleting the cart, serialize against its mutation and confirmation paths.
        lockOriginalCart(order);
        var reasons = new ArrayList<String>();
        if (policy.highAmount(order.getPayTotal())) reasons.add("支払い合計が設定金額以上");
        Instant recentFrom = now.minus(1, ChronoUnit.HOURS);
        boolean frequent = policy.frequent(details.countRecent(order, recentFrom, now));
        if (frequent) reasons.add("1時間に3件以上の注文");
        if (policy.postalMismatch(order.getPostalCode(), order.getShipAddress())) {
            reasons.add("郵便番号と配送先都道府県の不一致または対応表未登録");
        }
        Instant deadline = reasons.isEmpty() ? null : policy.nextBusinessNoon(now);
        order.complete(deadline);
        if (authorization != null) {
            details.updatePayment(id, "20", authorization.transactionId(), now, authorization.expiresAt(), actor);
        }
        orders.flush();
        details.statusLog(id, "10", order.getStatusCode(), reasons.isEmpty() ? null : String.join("、", reasons),
                actor, now);
        if (frequent) details.holdRecent(order, recentFrom, now, deadline);
        enqueue(order, actor, now);
        details.deleteCart(order.getSourceCartId());
        return state(order);
    }

    @Transactional
    public State cancel(long id, String reason, String actor, Instant now) {
        var order = lock(id);
        if (!"10".equals(order.getStatusCode())) return state(order);
        lockOriginalCart(order);
        order.cancelPending();
        details.updatePayment(id, "30", null, now, null, actor);
        for (var line : details.items(id)) {
            if (inventory.release(line.skuId(), line.quantity(), now, actor) != 1) {
                throw new IllegalStateException("Inventory reservation missing");
            }
        }
        details.restoreCoupon(id, actor, now);
        if (order.getPointUsed() > 0) points.restore(order.getMemberId(), id, order.getPointUsed(), now, actor);
        orders.flush();
        details.statusLog(id, "10", "90", reason, actor, now);
        return state(order);
    }

    @Transactional(readOnly = true)
    public State current(long id) {
        return state(orders.findById(id).orElseThrow(() -> new BusinessException("E0004")));
    }

    private void lockOriginalCart(CustomerOrder order) {
        // Cart ID is immutable on the order; lock the specific original cart, not any later member cart.
        carts.lockByCartId(order.getSourceCartId());
    }

    private CustomerOrder lock(long id) {
        return orders.lockById(id).orElseThrow(() -> new BusinessException("E0004"));
    }

    private State ownedState(CustomerOrder order, CartOwner owner, String email) {
        if (!Objects.equals(order.getMemberId(), owner.memberId())
                || owner.memberId() == null && !Objects.equals(order.getContactEmail(), email)) {
            throw new BusinessException("E0004");
        }
        return state(order);
    }

    private State state(CustomerOrder order) {
        var payment = details.payment(order.getOrderId());
        return new State(order.getOrderId(), order.getOrderNo(), order.getStatusCode(), order.getPayTotal(),
                payment.statusCode(), payment.transactionId());
    }

    private void enqueue(CustomerOrder order, String actor, Instant now) {
        var params = mapper.createObjectNode();
        params.put("recipientName", order.getRecipientName());
        params.put("orderNo", order.getOrderNo());
        params.put("orderedAt", order.getOrderedAt().toString());
        var items = params.putArray("items");
        for (var item : details.mailItems(order.getOrderId())) {
            var row = items.addObject();
            row.put("productName", item.productName());
            row.put("color", item.color());
            row.put("size", item.size());
            row.put("quantity", item.quantity());
            row.put("unitPrice", item.amount());
        }
        params.put("itemTotal", order.getItemTotal());
        params.put("couponDiscount", order.getCouponDiscount());
        params.put("pointUsed", order.getPointUsed());
        params.put("shippingFee", order.getShippingFee());
        params.put("payTotal", order.getPayTotal());
        params.put("taxTotal", order.getTaxTotal());
        params.put("postalCode", order.getPostalCode());
        params.put("shipAddress", order.getShipAddress());
        params.put("deliveryDate", order.getDeliveryDate() == null ? "指定なし" : order.getDeliveryDate().toString());
        params.put("deliverySlotCode", order.getDeliverySlotCode());
        params.put("member", order.getMemberId() != null);
        mail.enqueue(MailTemplateCode.ML0003, order.getContactEmail(), params, actor, now);
    }
}
