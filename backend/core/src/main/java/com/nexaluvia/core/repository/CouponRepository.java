package com.nexaluvia.core.repository;

import org.springframework.data.jpa.repository.Modifying;
import java.time.Instant;
import com.nexaluvia.core.entity.Coupon;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CouponRepository extends Repository<Coupon, Long> {
    Optional<Coupon> findByCouponId(Long couponId);

    Optional<Coupon> findByCouponCodeAndDeletedAtIsNull(String couponCode);

    @Query(value = """
            SELECT product_id FROM ec.coupon_excluded_products
            WHERE coupon_id = :id AND deleted_at IS NULL
            """, nativeQuery = true)
    List<Long> excludedProductIds(@Param("id") long couponId);

    @Query(value = """
            SELECT EXISTS(SELECT 1 FROM ec.coupon_uses
            WHERE coupon_id = :id AND member_id = :memberId
              AND canceled_at IS NULL AND deleted_at IS NULL)
            """, nativeQuery = true)
    boolean alreadyUsed(@Param("id") long couponId, @Param("memberId") long memberId);

    /** Reserve one use while checking the global limit atomically. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ec.coupons SET used_count = used_count + 1,
                updated_at = :now, updated_by = :actor
            WHERE coupon_id = :id AND deleted_at IS NULL
              AND (usage_limit IS NULL OR used_count < usage_limit)
            """, nativeQuery = true)
    int reserveUse(@Param("id") long id, @Param("now") Instant now, @Param("actor") String actor);
}
