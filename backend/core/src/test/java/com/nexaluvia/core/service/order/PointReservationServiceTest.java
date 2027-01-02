package com.nexaluvia.core.service.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexaluvia.core.entity.PointEntry;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.repository.PointEntryRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PointReservationServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00Z");
    private static final long MEMBER = 1L;
    private static final long ORDER = 2L;
    private static final String ACTOR = "member:1";
    private final MemberRepository members = mock(MemberRepository.class);
    private final PointEntryRepository entries = mock(PointEntryRepository.class);
    private final PointReservationService service = new PointReservationService(members, entries);

    @Test
    void zeroPointsDoNotTouchDatabase() {
        assertEquals(List.of(), service.reserve(MEMBER, 0, NOW, ACTOR));
        service.restore(MEMBER, ORDER, 0, NOW, ACTOR);
        verifyNoInteractions(members, entries);
    }

    @Test
    void consumesEarliestExpiryFirstAndRecordsEachUsageSeparately() {
        Instant soon = NOW.plus(1, ChronoUnit.DAYS);
        Instant later = NOW.plus(60, ChronoUnit.DAYS);
        var first = PointEntry.restored(MEMBER, ORDER, 40, soon);
        var second = PointEntry.restored(MEMBER, ORDER, 100, later);
        when(members.debitPoints(MEMBER, 70, NOW, ACTOR)).thenReturn(1);
        when(entries.lockAvailable(MEMBER, NOW)).thenReturn(List.of(first, second));

        var usage = service.reserve(MEMBER, 70, NOW, ACTOR);
        assertEquals(List.of(new PointReservationService.Usage(40, soon),
                new PointReservationService.Usage(30, later)), usage);
        assertEquals(0, first.getRemaining());
        assertEquals(70, second.getRemaining());

        service.recordUsage(MEMBER, ORDER, usage);
        var captor = ArgumentCaptor.forClass(PointEntry.class);
        verify(entries, org.mockito.Mockito.times(2)).save(captor.capture());
        assertEquals(List.of(-40, -30), captor.getAllValues().stream().map(PointEntry::getPoints).toList());
        assertEquals(List.of(soon, later), captor.getAllValues().stream().map(PointEntry::getExpiresAt).toList());
        assertEquals(List.of("20", "20"), captor.getAllValues().stream().map(PointEntry::getEntryCode).toList());
    }

    @Test
    void staleBalanceFailsBeforeLockingLedger() {
        when(members.debitPoints(MEMBER, 100, NOW, ACTOR)).thenReturn(0);
        assertThrows(BusinessException.class, () -> service.reserve(MEMBER, 100, NOW, ACTOR));
        verifyNoInteractions(entries);
    }

    @Test
    void insufficientUnexpiredLedgerFailsForCallerToRollBack() {
        when(members.debitPoints(MEMBER, 100, NOW, ACTOR)).thenReturn(1);
        when(entries.lockAvailable(MEMBER, NOW)).thenReturn(List.of(
                PointEntry.restored(MEMBER, ORDER, 30, NOW.plus(1, ChronoUnit.DAYS))));
        assertThrows(BusinessException.class, () -> service.reserve(MEMBER, 100, NOW, ACTOR));
        verify(entries, never()).save(any());
    }

    @Test
    void restorationExtendsOnlyExpiringPointsAndWritesPositiveEntries() {
        Instant expired = NOW.minus(1, ChronoUnit.DAYS);
        Instant later = NOW.plus(60, ChronoUnit.DAYS);
        when(entries.findByOrderIdAndEntryCodeOrderByPointEntryId(ORDER, "20")).thenReturn(List.of(
                PointEntry.used(MEMBER, ORDER, 40, expired), PointEntry.used(MEMBER, ORDER, 60, later)));
        when(members.creditPoints(MEMBER, 100, NOW, ACTOR)).thenReturn(1);
        service.restore(MEMBER, ORDER, 100, NOW, ACTOR);
        var captor = ArgumentCaptor.forClass(PointEntry.class);
        verify(entries, org.mockito.Mockito.times(2)).save(captor.capture());
        assertEquals(List.of(40, 60), captor.getAllValues().stream().map(PointEntry::getPoints).toList());
        assertEquals(List.of(40, 60), captor.getAllValues().stream().map(PointEntry::getRemaining).toList());
        assertEquals(List.of(NOW.plus(30, ChronoUnit.DAYS), later),
                captor.getAllValues().stream().map(PointEntry::getExpiresAt).toList());
        assertEquals(List.of("40", "40"), captor.getAllValues().stream().map(PointEntry::getEntryCode).toList());
    }
}
