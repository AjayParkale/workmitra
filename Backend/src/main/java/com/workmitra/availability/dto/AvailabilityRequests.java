package com.workmitra.availability.dto;

import static com.workmitra.worker.dto.WorkerRequests.issue;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.workmitra.availability.dto.AvailabilityDtos.Period;
import com.workmitra.availability.dto.AvailabilityDtos.Shift;
import com.workmitra.worker.dto.WorkerRequests;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class AvailabilityRequests {
    private static final Pattern TIME = Pattern.compile("[0-9]{2}:[0-5][0-9]");
    private final ObjectReader reader;

    public AvailabilityRequests(ObjectMapper mapper) {
        reader = mapper.readerFor(JsonNode.class)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public List<Shift> schedule(byte[] body) {
        JsonNode root = object(body, Set.of("slots"));
        JsonNode slots = required(root, "slots");
        if (!slots.isArray()) {
            throw issue("slots", "INVALID_TYPE");
        }
        List<Shift> shifts = new ArrayList<>();
        for (JsonNode slot : slots) {
            if (!slot.isObject()) {
                throw issue("slots", "INVALID_TYPE");
            }
            checkFields(slot, Set.of("dayOfWeek", "startTime", "endTime"));
            JsonNode day = required(slot, "dayOfWeek");
            if (!day.isIntegralNumber()) {
                throw issue("dayOfWeek", "INVALID_TYPE");
            }
            if (!day.canConvertToInt() || day.intValue() < 1 || day.intValue() > 7) {
                throw issue("dayOfWeek", "INVALID_VALUE");
            }
            int start = minutes(slot, "startTime", 0, 1439);
            int end = minutes(slot, "endTime", 1, 1440);
            if (start >= end) {
                throw issue("endTime", "INVALID_VALUE");
            }
            shifts.add(new Shift(day.intValue(), start, end));
        }
        shifts.sort(Comparator.comparingInt(Shift::dayOfWeek).thenComparingInt(Shift::startMinute));
        for (int i = 1; i < shifts.size(); i++) {
            Shift previous = shifts.get(i - 1);
            Shift current = shifts.get(i);
            if (previous.dayOfWeek() == current.dayOfWeek() && previous.endMinute() > current.startMinute()) {
                throw issue("slots", "INVALID_VALUE");
            }
        }
        return shifts;
    }

    public Period timeOff(byte[] body) {
        JsonNode root = object(body, Set.of("startAt", "endAt", "reason"));
        OffsetDateTime start = timestamp(root, "startAt");
        OffsetDateTime end = timestamp(root, "endAt");
        if (!start.isBefore(end)) {
            throw issue("endAt", "INVALID_VALUE");
        }
        String reason = null;
        if (root.hasNonNull("reason")) {
            reason = WorkerRequests.text(string(root, "reason"), "reason", 0, 500, true);
            if (reason.isEmpty()) {
                reason = null;
            }
        }
        return new Period(start, end, reason);
    }

    private JsonNode object(byte[] body, Set<String> allowed) {
        if (body == null) {
            throw issue(null, "INVALID_JSON");
        }
        JsonNode root;
        try {
            root = reader.readValue(body);
        } catch (IOException failure) {
            throw issue(null, "INVALID_JSON");
        }
        if (root == null || !root.isObject()) {
            throw issue(null, "INVALID_JSON");
        }
        checkFields(root, allowed);
        return root;
    }

    private static void checkFields(JsonNode object, Set<String> allowed) {
        object.fieldNames().forEachRemaining(field -> {
            if (!allowed.contains(field)) {
                throw issue(null, "UNEXPECTED_FIELD");
            }
        });
    }

    private static JsonNode required(JsonNode object, String field) {
        if (!object.hasNonNull(field)) {
            throw issue(field, "REQUIRED");
        }
        return object.get(field);
    }

    private static String string(JsonNode object, String field) {
        JsonNode value = required(object, field);
        if (!value.isTextual()) {
            throw issue(field, "INVALID_TYPE");
        }
        return value.textValue();
    }

    private static int minutes(JsonNode slot, String field, int min, int max) {
        return minutes(string(slot, field), field, min, max);
    }

    public static int minutes(String value, String field, int min, int max) {
        if (!TIME.matcher(value).matches()) {
            throw issue(field, "INVALID_VALUE");
        }
        int minutes = Integer.parseInt(value, 0, 2, 10) * 60 + Integer.parseInt(value, 3, 5, 10);
        if (minutes < min || minutes > max) {
            throw issue(field, "INVALID_VALUE");
        }
        return minutes;
    }

    private static OffsetDateTime timestamp(JsonNode object, String field) {
        try {
            return OffsetDateTime.parse(string(object, field));
        } catch (DateTimeParseException failure) {
            throw issue(field, "INVALID_VALUE");
        }
    }
}
