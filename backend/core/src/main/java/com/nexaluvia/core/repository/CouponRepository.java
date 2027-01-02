package com.nexaluvia.core.repository;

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
}
