package com.workmitra.availability.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class AvailabilityDtos {
    // The API uses a fixed +05:30 even for historical dates with a different local offset.
    private static final ZoneOffset KOLKATA = ZoneOffset.ofHoursMinutes(5, 30);

    private AvailabilityDtos() {}

    public record Shift(int dayOfWeek, int startMinute, int endMinute) {
        public String startTime() {
            return format(startMinute);
        }

        public String endTime() {
            return format(endMinute);
        }

        private static String format(int minutes) {
            return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
        }
    }

    public record Slot(String scheduleId, int dayOfWeek, String startTime, String endTime) {}

    public record Schedule(List<Slot> slots) {}

    public record Period(OffsetDateTime startAt, OffsetDateTime endAt, String reason) {}

    public record TimeOff(String timeOffId, String startAt, String endAt,
            @JsonInclude(JsonInclude.Include.ALWAYS) String reason) {
        public static TimeOff from(long id, OffsetDateTime start, OffsetDateTime end, String reason) {
            return new TimeOff(Long.toString(id), format(start), format(end), reason);
        }

        private static String format(OffsetDateTime value) {
            return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value.withOffsetSameInstant(KOLKATA));
        }
    }
}
