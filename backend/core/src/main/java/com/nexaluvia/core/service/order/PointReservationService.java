package com.nexaluvia.core.service.order;

import com.nexaluvia.core.entity.PointEntry;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.repository.PointEntryRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Shared AP0015/AP0017 point ledger operations, always within the caller's write transaction. */
@Transactional(propagation = Propagation.MANDATORY)
public class PointReservationService {
    public record Usage(int points, Instant expiresAt) {}

    private final MemberRepository members;
    private final PointEntryRepository entries;

    public PointReservationService(MemberRepository members, PointEntryRepository entries) {
        this.members = members;
        this.entries = entries;
    }

    public List<Usage> reserve(long memberId, int points, Instant now, String actor) {
        if (points < 0) throw new IllegalArgumentException("Negative point reservation");
        if (points == 0) return List.of();
        if (members.debitPoints(memberId, points, now, actor) != 1) {
            throw new BusinessException("E3004");
        }
        var usage = new ArrayList<Usage>();
        int outstanding = points;
        for (var entry : entries.lockAvailable(memberId, now)) {
            int take = Math.min(outstanding, entry.getRemaining());
            entry.consume(take);
            usage.add(new Usage(take, entry.getExpiresAt()));
            outstanding -= take;
            if (outstanding == 0) break;
        }
        if (outstanding != 0) throw new BusinessException("E3004");
        return List.copyOf(usage);
    }

    public void recordUsage(long memberId, long orderId, List<Usage> usage) {
        usage.forEach(item -> entries.save(PointEntry.used(memberId, orderId, item.points(), item.expiresAt())));
    }

    /** Caller must lock the order and ensure that the compensation was not already applied. */
    public void restore(long memberId, long orderId, int points, Instant now, String actor) {
        if (points < 0) throw new IllegalArgumentException("Negative point restoration");
        if (points == 0) return;
        var used = entries.findByOrderIdAndEntryCodeOrderByPointEntryId(orderId, "20");
        if (used.stream().anyMatch(entry -> entry.getMemberId() != memberId)
                || used.stream().mapToLong(entry -> -(long) entry.getPoints()).sum() != points) {
            throw new IllegalStateException("Point usage does not match order");
        }
        if (members.creditPoints(memberId, points, now, actor) != 1) {
            throw new IllegalStateException("Point restoration member missing");
        }
        Instant minimumExpiry = now.plus(30, ChronoUnit.DAYS);
        for (var entry : used) {
            Instant originalExpiry = entry.getExpiresAt();
            Instant expiresAt = originalExpiry.isAfter(minimumExpiry) ? originalExpiry : minimumExpiry;
            entries.save(PointEntry.restored(memberId, orderId, Math.negateExact(entry.getPoints()), expiresAt));
        }
    }
}
