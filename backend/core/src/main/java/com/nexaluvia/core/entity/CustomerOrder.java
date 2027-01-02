package com.nexaluvia.core.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@DynamicUpdate
@Table(schema = "ec", name = "orders")
@SQLRestriction("deleted_at IS NULL")
public class CustomerOrder extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "order_no", nullable = false, length = 16)
    private String orderNo;

    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "contact_email", nullable = false, length = 254)
    private String contactEmail;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status_code", nullable = false, length = 2)
    private String statusCode;

    @Column(name = "recipient_name", nullable = false, length = 80)
    private String recipientName;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "postal_code", nullable = false, length = 7)
    private String postalCode;

    @Column(name = "ship_address", nullable = false, length = 310)
    private String shipAddress;

    @Column(name = "ship_phone", nullable = false, length = 11)
    private String shipPhone;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "shipping_method_code", nullable = false, length = 2)
    private String shippingMethodCode;

    @Column(name = "delivery_date")
    private LocalDate deliveryDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "delivery_slot_code", length = 2)
    private String deliverySlotCode;

    @Column(name = "item_total", nullable = false)
    private int itemTotal;

    @Column(name = "coupon_discount", nullable = false)
    private int couponDiscount;

    @Column(name = "shipping_fee", nullable = false)
    private int shippingFee;

    @Column(name = "point_used", nullable = false)
    private int pointUsed;

    @Column(name = "pay_total", nullable = false)
    private int payTotal;

    @Column(name = "tax_total", nullable = false)
    private int taxTotal;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "ordered_at", nullable = false)
    private Instant orderedAt;

    @Column(name = "terms_version", length = 20)
    private String termsVersion;

    @Column(name = "terms_agreed_at")
    private Instant termsAgreedAt;

    @Column(name = "confirm_due_at")
    private Instant confirmDueAt;

    @Column(name = "warehouse_sent_at")
    private Instant warehouseSentAt;

    @Column(name = "points_granted_at")
    private Instant pointsGrantedAt;

    @Column(name = "source_cart_id")
    private UUID sourceCartId;

    protected CustomerOrder() {}

    public record Shipping(String recipientName, String postalCode, String shipAddress, String shipPhone,
            String shippingMethodCode, LocalDate deliveryDate, String deliverySlotCode) {}
    public record Amounts(int itemTotal, int couponDiscount, int shippingFee, int pointUsed, int payTotal, int taxTotal) {}

    public CustomerOrder(String orderNo, Long memberId, String contactEmail, String key, UUID cartId,
            Instant orderedAt, String termsVersion, Shipping shipping, Amounts amounts) {
        this.orderNo = orderNo;
        this.memberId = memberId;
        this.contactEmail = contactEmail;
        this.statusCode = "10";
        this.idempotencyKey = key;
        this.sourceCartId = cartId;
        this.orderedAt = orderedAt;
        this.termsVersion = memberId == null ? termsVersion : null;
        this.termsAgreedAt = memberId == null ? orderedAt : null;
        this.recipientName = shipping.recipientName();
        this.postalCode = shipping.postalCode();
        this.shipAddress = shipping.shipAddress();
        this.shipPhone = shipping.shipPhone();
        this.shippingMethodCode = shipping.shippingMethodCode();
        this.deliveryDate = shipping.deliveryDate();
        this.deliverySlotCode = shipping.deliverySlotCode();
        this.itemTotal = amounts.itemTotal();
        this.couponDiscount = amounts.couponDiscount();
        this.shippingFee = amounts.shippingFee();
        this.pointUsed = amounts.pointUsed();
        this.payTotal = amounts.payTotal();
        this.taxTotal = amounts.taxTotal();
    }

    public void complete(Instant confirmationDeadline) {
        if (!"10".equals(statusCode)) throw new IllegalStateException("Order not pending");
        statusCode = confirmationDeadline == null ? "20" : "15";
        confirmDueAt = confirmationDeadline;
    }

    public void cancelPending() {
        if (!"10".equals(statusCode)) throw new IllegalStateException("Order not pending");
        statusCode = "90";
        confirmDueAt = null;
    }
}
