package com.workmitra.booking.dto;

import static com.workmitra.common.StrictJson.decimal;
import static com.workmitra.common.StrictJson.requirePair;
import static com.workmitra.worker.dto.WorkerRequests.issue;

import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.availability.dto.AvailabilityRequests;
import com.workmitra.common.StrictJson;
import com.workmitra.common.StrictJson.Value;
import com.workmitra.worker.dto.WorkerRequests;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class BookingRequests {
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern TIMESTAMP = Pattern.compile(
            "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:00(?:Z|[+-][0-9]{2}:[0-9]{2})");
    private final StrictJson json;

    public record Requirements(String description, long skillId, String workType, OffsetDateTime startAt,
            OffsetDateTime endAt, int dailyStart, int dailyEnd, BigDecimal budget, String address,
            BigDecimal latitude, BigDecimal longitude) {}
    public record Invitation(long serviceRequestId, long workerId) {}
    public record Quote(BigDecimal amount, String details, Long predecessor) {}
    public record Decision(boolean accepted, String reason) {}
    public record CompletionDecision(long reportEventId, boolean confirmed, String reason) {}

    public BookingRequests(ObjectMapper mapper) {
        json = new StrictJson(mapper);
    }

    public Requirements requirements(byte[] body) {
        var values = json.readObject(body, List.of("description", "skillId", "workType", "workersRequired",
                "startAt", "endAt", "dailyStartTime", "dailyEndTime", "budgetAmount", "address", "latitude", "longitude"));
        String type = string(values, "workType");
        if (!Set.of("HOME_SERVICE", "AGRICULTURAL").contains(type)) throw issue("workType", "INVALID_VALUE");
        Value count = required(values, "workersRequired");
        if (count.token() != JsonToken.VALUE_NUMBER_INT) throw issue("workersRequired", "INVALID_TYPE");
        if (!count.number().equals("1")) throw issue("workersRequired", "INVALID_VALUE");
        var start = timestamp(values, "startAt");
        var end = timestamp(values, "endAt");
        int first = AvailabilityRequests.minutes(string(values, "dailyStartTime"), "dailyStartTime", 0, 1439);
        int last = AvailabilityRequests.minutes(string(values, "dailyEndTime"), "dailyEndTime", 1, 1440);
        if (first >= last) throw issue("dailyEndTime", "INVALID_VALUE");
        // Every interior date has a full window. Only the first and last can be clipped.
        int firstMinute = start.atZoneSameInstant(INDIA).toLocalTime().toSecondOfDay() / 60;
        int lastMinute = end.atZoneSameInstant(INDIA).toLocalTime().toSecondOfDay() / 60;
        if (!start.isBefore(end) || firstMinute >= last || (lastMinute != 0 && lastMinute <= first)) {
            throw issue("endAt", "INVALID_VALUE");
        }
        var lat = optionalDecimal(values, "latitude", 6, "-90", "90");
        var lon = optionalDecimal(values, "longitude", 6, "-180", "180");
        requirePair(lat, "latitude", lon, "longitude");
        return new Requirements(text(values, "description", 10, 4000), id(values, "skillId"), type, start, end,
                first, last, optionalDecimal(values, "budgetAmount", 2, "0", "9999999999.99"),
                text(values, "address", 5, 500), lat, lon);
    }

    public Invitation invitation(byte[] body) {
        var values = json.readObject(body, List.of("serviceRequestId", "workerId"));
        return new Invitation(id(values, "serviceRequestId"), id(values, "workerId"));
    }

    public Quote quotation(byte[] body) {
        var values = json.readObject(body, List.of("amount", "details", "replacesQuotationId"));
        required(values, "amount");
        if (!values.containsKey("replacesQuotationId")) throw issue("replacesQuotationId", "REQUIRED");
        Long predecessor = values.get("replacesQuotationId").isNull() ? null : id(values, "replacesQuotationId");
        return new Quote(decimal(values, "amount", 2, "0", "9999999999.99", true),
                optionalText(values, "details"), predecessor);
    }

    public Decision respond(byte[] body) {
        return decision(json.readObject(body, List.of("decision", "reason")), "ACCEPT", "REJECT");
    }

    public boolean approve(byte[] body) {
        String choice = string(json.readObject(body, List.of("decision")), "decision");
        return switch (choice) {
            case "APPROVE" -> true;
            case "REJECT" -> false;
            default -> throw issue("decision", "INVALID_VALUE");
        };
    }

    public CompletionDecision completion(byte[] body) {
        var values = json.readObject(body, List.of("decision", "reportEventId", "reason"));
        Decision decision = decision(values, "CONFIRM", "DISPUTE");
        return new CompletionDecision(id(values, "reportEventId"), decision.accepted(), decision.reason());
    }

    public String cancellation(byte[] body) {
        return text(json.readObject(body, List.of("reason")), "reason", 1, 1000);
    }

    public void start(byte[] body) {
        json.readObject(body, List.of());
    }

    public String notes(byte[] body) {
        return optionalText(json.readObject(body, List.of("completionNotes")), "completionNotes");
    }

    private static Decision decision(Map<String, Value> values, String yes, String no) {
        String choice = string(values, "decision");
        if (choice.equals(yes)) {
            if (values.containsKey("reason")) throw issue(null, "UNEXPECTED_FIELD");
            return new Decision(true, null);
        }
        if (!choice.equals(no)) throw issue("decision", "INVALID_VALUE");
        return new Decision(false, text(values, "reason", 1, 1000));
    }

    private static Value required(Map<String, Value> values, String field) {
        Value value = values.get(field);
        if (value == null || value.isNull()) throw issue(field, "REQUIRED");
        return value;
    }

    private static String string(Map<String, Value> values, String field) {
        var value = required(values, field);
        if (value.token() != JsonToken.VALUE_STRING) throw issue(field, "INVALID_TYPE");
        return WorkerRequests.text(value.node().textValue(), field, 0, Integer.MAX_VALUE, false);
    }

    private static long id(Map<String, Value> values, String field) {
        return WorkerRequests.positiveId(string(values, field), field);
    }

    private static String text(Map<String, Value> values, String field, int min, int max) {
        return WorkerRequests.text(string(values, field), field, min, max, true);
    }

    private static String optionalText(Map<String, Value> values, String field) {
        if (!values.containsKey(field) || values.get(field).isNull()) return null;
        String value = text(values, field, 0, 2000);
        return value.isEmpty() ? null : value;
    }

    private static BigDecimal optionalDecimal(Map<String, Value> values, String field, int scale, String min, String max) {
        return values.containsKey(field) ? decimal(values, field, scale, min, max, true) : null;
    }

    private static OffsetDateTime timestamp(Map<String, Value> values, String field) {
        String value = string(values, field);
        if (!TIMESTAMP.matcher(value).matches() || value.startsWith("0000")) throw issue(field, "INVALID_VALUE");
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException failure) {
            throw issue(field, "INVALID_VALUE");
        }
    }
}
