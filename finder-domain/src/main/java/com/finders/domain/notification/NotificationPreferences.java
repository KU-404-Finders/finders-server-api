package com.finders.domain.notification;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

public record NotificationPreferences(boolean chatEnabled, boolean commentEnabled, boolean similarItemEnabled,
                                      BigDecimal similarityThreshold, QuietHours quietHours) {
    public static final NotificationPreferences DEFAULTS = new NotificationPreferences(true, true, true,
            new BigDecimal("0.50"), new QuietHours(false, LocalTime.of(23, 0), LocalTime.of(8, 0), "Asia/Seoul"));

    public NotificationPreferences {
        if (similarityThreshold == null || similarityThreshold.scale() > 2
                || similarityThreshold.compareTo(new BigDecimal("0.01")) < 0
                || similarityThreshold.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("유사 게시글 기준 점수는 0.01~1.00 사이, 소수 둘째 자리까지 입력하세요.");
        }
    }

    public record QuietHours(boolean enabled, LocalTime start, LocalTime end, String timeZone) {
        public QuietHours {
            if (start == null || end == null || start.equals(end) || start.getNano() != 0 || end.getNano() != 0) {
                throw new IllegalArgumentException("방해 금지 시작과 종료는 초 단위까지 서로 다른 시각으로 입력하세요.");
            }
            if (timeZone == null || timeZone.length() > 100 || !ZoneId.getAvailableZoneIds().contains(timeZone)) {
                throw new IllegalArgumentException("유효한 IANA 시간대를 입력하세요.");
            }
        }

        public boolean includes(Instant instant) {
            if (!enabled) return false;
            LocalTime local = instant.atZone(ZoneId.of(timeZone)).toLocalTime();
            if (start.isBefore(end)) return !local.isBefore(start) && local.isBefore(end);
            return !local.isBefore(start) || local.isBefore(end);
        }
    }

    public record Patch(Boolean chatEnabled, Boolean commentEnabled, Boolean similarItemEnabled,
                        BigDecimal similarityThreshold, QuietPatch quietHours) {}

    public record QuietPatch(Boolean enabled, LocalTime start, LocalTime end, String timeZone) {}
}
