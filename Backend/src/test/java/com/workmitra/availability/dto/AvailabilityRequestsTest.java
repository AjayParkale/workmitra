package com.workmitra.availability.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import com.workmitra.availability.dto.AvailabilityDtos.Shift;
import com.workmitra.availability.dto.AvailabilityDtos.TimeOff;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class AvailabilityRequestsTest {
    private final AvailabilityRequests requests = new AvailabilityRequests(new ObjectMapper());

    @Test
    void preservesMidnightAndAllowsAdjacentShifts() {
        var shifts = requests.schedule(bytes("""
                {"slots":[{"dayOfWeek":7,"startTime":"23:59","endTime":"24:00"},
                          {"dayOfWeek":7,"startTime":"00:00","endTime":"23:59"}]}
                """));
        assertThat(shifts).containsExactly(new Shift(7, 0, 1439), new Shift(7, 1439, 1440));
        assertThat(shifts.getLast().endTime()).isEqualTo("24:00");
        assertThat(requests.schedule(bytes("{\"slots\":[]}"))).isEmpty();
    }

    @Test
    void rejectsOverlapsAndInvalidSlotFields() {
        String slot = """
                {"dayOfWeek":1,"startTime":"09:00","endTime":"12:00"}
                """;
        String week = "{\"slots\":[" + slot + "]}";
        var overlap = assertThrows(ApiException.class,
                () -> requests.schedule(bytes("{\"slots\":[" + slot + "," + slot + "]}")));
        assertThat(overlap.response().error().details()).containsExactly(new FieldIssue("slots", "INVALID_VALUE"));
        for (String invalid : new String[]{week.replace("09:00", "24:00"), week.replace("12:00", "24:01"),
                week.replace("09:00", "9:00"), week.replace("09:00", "09:60"),
                week.replace("12:00", "09:00"), week.replace("dayOfWeek\":1", "dayOfWeek\":1.0"),
                week.replace("dayOfWeek\":1", "dayOfWeek\":1,\"isActive\":true"), week + "{}"}) {
            assertThrows(ApiException.class, () -> requests.schedule(bytes(invalid)));
        }
    }

    @Test
    void comparesInstantsAndNormalizesOffsetsAndReasons() {
        String body = """
                {"startAt":"2030-06-03T03:30:00Z","endAt":"2030-06-03T08:00:00+02:00","reason":"  %s  "}
                """;
        var period = requests.timeOff(bytes(body.formatted("🌿".repeat(500))));
        assertThat(period.reason()).isEqualTo("🌿".repeat(500));
        var result = TimeOff.from(42, period.startAt(), period.endAt(), period.reason());
        assertThat(result.timeOffId()).isEqualTo("42");
        assertThat(result.startAt()).isEqualTo("2030-06-03T09:00:00+05:30");
        assertThat(result.endAt()).isEqualTo("2030-06-03T11:30:00+05:30");
        assertThat(requests.timeOff(bytes(body.formatted("\\t\\n"))).reason()).isNull();
        assertThrows(ApiException.class, () -> requests.timeOff(bytes(body.formatted("a".repeat(501)))));
        assertThrows(ApiException.class, () -> requests.timeOff(bytes(body.formatted("").replace("Z", ""))));
        assertThrows(ApiException.class, () -> requests.timeOff(bytes(body.formatted("").replace("08:00", "05:30"))));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
