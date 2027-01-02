package com.nexaluvia.core.service.order;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** AP0015 validation and confirmation risk settings. */
public final class OrderPolicy {
    public static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");
    private static final List<String> PREFECTURES = List.of(
            "北海道", "青森県", "岩手県", "宮城県", "秋田県", "山形県", "福島県",
            "茨城県", "栃木県", "群馬県", "埼玉県", "千葉県", "東京都", "神奈川県",
            "新潟県", "富山県", "石川県", "福井県", "山梨県", "長野県", "岐阜県", "静岡県",
            "愛知県", "三重県", "滋賀県", "京都府", "大阪府", "兵庫県", "奈良県", "和歌山県",
            "鳥取県", "島根県", "岡山県", "広島県", "山口県", "徳島県", "香川県", "愛媛県", "高知県",
            "福岡県", "佐賀県", "長崎県", "熊本県", "大分県", "宮崎県", "鹿児島県", "沖縄県");
    private final String termsVersion;
    private final Map<String, String> postalPrefectures;
    private final Set<LocalDate> holidays;
    private final int reviewAmount;
    private final int reviewCount;

    public OrderPolicy(String termsVersion, Map<String, String> postalPrefectures, Set<LocalDate> holidays,
            int reviewAmount, int reviewCount) {
        if (termsVersion != null && termsVersion.length() > 20 || reviewAmount <= 0 || reviewCount < 2) {
            throw new IllegalArgumentException("Invalid order settings");
        }
        postalPrefectures.forEach((postal, prefecture) -> {
            if (!postal.matches("[0-9]{7}") || !PREFECTURES.contains(prefecture)) {
                throw new IllegalArgumentException("Invalid postal prefecture mapping");
            }
        });
        this.termsVersion = termsVersion;
        this.postalPrefectures = Map.copyOf(postalPrefectures);
        this.holidays = Set.copyOf(holidays);
        this.reviewAmount = reviewAmount;
        this.reviewCount = reviewCount;
    }

    public boolean termsCurrent(String version) {
        return termsVersion != null && !termsVersion.isBlank() && termsVersion.equals(version);
    }

    public static String prefecture(String address) {
        if (address == null) return null;
        return PREFECTURES.stream().filter(address::startsWith).findFirst().orElse(null);
    }

    public boolean postalMismatch(String postal, String address) {
        String prefecture = postalPrefectures.get(postal);
        return prefecture == null || !prefecture.equals(prefecture(address));
    }

    public boolean highAmount(int amount) { return amount >= reviewAmount; }
    public boolean frequent(long count) { return count >= reviewCount; }

    public Instant nextBusinessNoon(Instant now) {
        LocalDate day = now.atZone(JAPAN).toLocalDate().plusDays(1);
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY
                || holidays.contains(day)) {
            day = day.plusDays(1);
        }
        return day.atTime(LocalTime.NOON).atZone(JAPAN).toInstant();
    }
}
