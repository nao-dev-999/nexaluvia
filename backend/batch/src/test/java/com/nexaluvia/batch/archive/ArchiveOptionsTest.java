package com.nexaluvia.batch.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ArchiveOptionsTest {

    private final LocalDate today = LocalDate.of(2026, 12, 30);

    @Test
    void defaultsToPreviousJapaneseCalendarDay() {
        var options = ArchiveOptions.parse(new String[]{"--batch-id", "BT0018"}, today);
        assertEquals(LocalDate.of(2026, 12, 29), options.targetDate());
        assertEquals("2026/12/29", options.datePath());
    }

    @Test
    void rejectsUnsupportedFutureOrExpiredDates() {
        for (String day : new String[]{"2026-12-31", "2026-12-16", "2026-02-30"}) {
            assertThrows(IllegalArgumentException.class, () -> ArchiveOptions.parse(
                    new String[]{"--batch-id", "BT0018", "--target-date", day}, today));
        }
        assertThrows(IllegalArgumentException.class, () -> ArchiveOptions.parse(
                new String[]{"--batch-id", "BT0017"}, today));
    }
}
