package com.nexaluvia.batch.archive;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public record ArchiveOptions(LocalDate targetDate, int timeoutMinutes) {

    public static final ZoneId JST = ZoneId.of("Asia/Tokyo");

    public static ArchiveOptions parse(String[] args, LocalDate today) {
        Map<String, String> values = new HashMap<>();
        Set<String> allowed = Set.of("--batch-id", "--target-date", "--timeout-minutes");
        for (int i = 0; i < args.length; i += 2) {
            if (i + 1 >= args.length || !allowed.contains(args[i]) || values.putIfAbsent(args[i], args[i + 1]) != null) {
                throw new IllegalArgumentException("Invalid batch arguments");
            }
        }
        if (!"BT0018".equals(values.get("--batch-id"))) {
            throw new IllegalArgumentException("Unsupported batch id");
        }
        try {
            LocalDate day = values.containsKey("--target-date")
                    ? LocalDate.parse(values.get("--target-date")) : today.minusDays(1);
            int minutes = Integer.parseInt(values.getOrDefault("--timeout-minutes", "90"));
            if (day.isAfter(today) || day.isBefore(today.minusDays(13)) || minutes < 1 || minutes > 90) {
                throw new IllegalArgumentException("Date or timeout outside safe range");
            }
            return new ArchiveOptions(day, minutes);
        } catch (DateTimeParseException | NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid date or timeout");
        }
    }

    public String datePath() {
        return "%04d/%02d/%02d".formatted(targetDate.getYear(), targetDate.getMonthValue(), targetDate.getDayOfMonth());
    }
}
