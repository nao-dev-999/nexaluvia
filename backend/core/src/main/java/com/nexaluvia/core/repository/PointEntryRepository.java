package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.PointEntry;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface PointEntryRepository extends Repository<PointEntry, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from PointEntry p
            where p.memberId = :id and p.remaining > 0 and p.expiresAt > :now
            order by p.expiresAt, p.pointEntryId
            """)
    List<PointEntry> lockAvailable(@Param("id") long memberId, @Param("now") Instant now);

    List<PointEntry> findByOrderIdAndEntryCodeOrderByPointEntryId(long orderId, String entryCode);

    PointEntry save(PointEntry entry);
}
