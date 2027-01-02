package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.Cart;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CartRepository extends Repository<Cart, UUID> {
    interface SnapshotRow {
        UUID getCartId();
        Long getCouponId();
        Integer getVersion();
        Long getItemId();
        Long getSkuId();
        Integer getQuantity();
        Integer getPriceWhenAdded();
    }

    String SNAPSHOT = """
            SELECT c.cart_id AS "cartId", c.coupon_id AS "couponId", c.version AS version,
                i.cart_item_id AS "itemId", i.sku_id AS "skuId", i.quantity AS quantity,
                i.price_when_added AS "priceWhenAdded"
            FROM ec.carts c LEFT JOIN ec.cart_items i ON c.cart_id = i.cart_id AND i.deleted_at IS NULL
            WHERE c.deleted_at IS NULL
            """;

    @Query(value = SNAPSHOT + " AND c.member_id = :memberId ORDER BY i.cart_item_id", nativeQuery = true)
    List<SnapshotRow> snapshotMember(@Param("memberId") long memberId);

    @Query(value = SNAPSHOT + " AND c.cart_id = :id AND c.member_id IS NULL ORDER BY i.cart_item_id", nativeQuery = true)
    List<SnapshotRow> snapshotGuest(@Param("id") UUID id);

    Optional<Cart> findByMemberId(Long memberId);
    Optional<Cart> findByCartIdAndMemberIdIsNull(UUID cartId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cart c where c.memberId = :memberId")
    Optional<Cart> lockMember(@Param("memberId") long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cart c where c.cartId = :id and c.memberId is null")
    Optional<Cart> lockGuest(@Param("id") UUID id);

    // ON CONFLICT prevents aborting the transaction when the member's first two adds race.
    @Modifying
    @Query(value = """
            INSERT INTO ec.carts(cart_id,member_id,last_updated_at,created_at,created_by,updated_at,updated_by)
            VALUES (:id,:memberId,:now,:now,:actor,:now,:actor)
            ON CONFLICT (member_id) WHERE deleted_at IS NULL DO NOTHING
            """, nativeQuery = true)
    int createCart(@Param("id") UUID id, @Param("memberId") Long memberId,
            @Param("now") Instant now, @Param("actor") String actor);

    @Modifying(flushAutomatically = true)
    @Query("update Cart c set c.couponId = :couponId, c.lastUpdatedAt = :now, c.updatedAt = :now, "
            + "c.updatedBy = :actor, c.version = c.version + 1 where c.cartId = :id")
    int updateCoupon(@Param("id") UUID id, @Param("couponId") Long couponId,
            @Param("now") Instant now, @Param("actor") String actor);

    // Explicit update increments even when two operations have the same timestamp.
    @Modifying(flushAutomatically = true)
    @Query("update Cart c set c.lastUpdatedAt = :now, c.updatedAt = :now, c.updatedBy = :actor, "
            + "c.version = c.version + 1 where c.cartId = :id")
    int touch(@Param("id") UUID id, @Param("now") Instant now, @Param("actor") String actor);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cart c where c.cartId = :id")
    Optional<Cart> lockByCartId(@Param("id") UUID id);

    @Query(value = """
            SELECT EXISTS(SELECT 1 FROM ec.orders WHERE source_cart_id = :id
                AND status_code = '10' AND deleted_at IS NULL)
            """, nativeQuery = true)
    boolean hasPendingOrder(@Param("id") UUID id);
}
