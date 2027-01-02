package com.nexaluvia.core.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import com.nexaluvia.core.entity.Member;

public interface MemberRepository extends Repository<Member, Long> {
    Optional<Member> findById(Long id);

    @Query("select m.pointBalance from Member m where m.memberId = :id")
    Optional<Integer> findPointBalance(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select account from Member account where account.memberId = :id")
    Optional<Member> findByIdForUpdate(@Param("id") long id);

    /** Explicit SQL intentionally omits version. Flush pending entity changes first. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ec.members
            SET login_fail_count = :count, locked_until = :until,
                updated_at = :now, updated_by = :actor
            WHERE member_id = :id AND deleted_at IS NULL
            """, nativeQuery = true)
    int updateLoginLock(@Param("id") long id, @Param("count") int count,
            @Param("until") Instant until, @Param("now") Instant now, @Param("actor") String actor);

    /** Debit only when sufficient points remain; this update does not advance version. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ec.members SET point_balance = point_balance - :points,
                updated_at = :now, updated_by = :actor
            WHERE member_id = :id AND deleted_at IS NULL
              AND point_balance >= :points AND :points > 0
            """, nativeQuery = true)
    int debitPoints(@Param("id") long id, @Param("points") int points,
            @Param("now") Instant now, @Param("actor") String actor);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ec.members SET point_balance = point_balance + :points,
                updated_at = :now, updated_by = :actor
            WHERE member_id = :id AND deleted_at IS NULL AND :points > 0
            """, nativeQuery = true)
    int creditPoints(@Param("id") long id, @Param("points") int points,
            @Param("now") Instant now, @Param("actor") String actor);
}
