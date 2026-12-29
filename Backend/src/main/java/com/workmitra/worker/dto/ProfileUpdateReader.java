package com.workmitra.worker.dto;

import static com.workmitra.common.StrictJson.decimal;
import static com.workmitra.common.StrictJson.requirePair;
import static com.workmitra.worker.dto.WorkerRequests.issue;

import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.common.StrictJson;
import com.workmitra.common.StrictJson.Value;
import com.workmitra.worker.dto.WorkerRequests.ProfileUpdate;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class ProfileUpdateReader {
    private static final List<String> FIELDS = List.of("bio", "experienceYears", "rateAmount", "rateUnit",
            "city", "area", "latitude", "longitude", "serviceRadiusKm", "skillIds");
    private static final Set<String> NULLABLE = Set.of("bio", "rateAmount", "rateUnit", "latitude", "longitude");
    private final StrictJson reader;

    public ProfileUpdateReader(ObjectMapper mapper) {
        this.reader = new StrictJson(mapper);
    }

    public ProfileUpdate read(byte[] body) {
        Map<String, Value> values = reader.readObject(body, FIELDS);
        for (String field : FIELDS) {
            if (!values.containsKey(field) || (values.get(field).isNull() && !NULLABLE.contains(field))) {
                throw issue(field, "REQUIRED");
            }
        }

        String bio = text(values, "bio", 0, 2000, false);
        int experience = experience(values.get("experienceYears"));
        BigDecimal rate = decimal(values, "rateAmount", 2, "0", "9999999999.99", false);
        String unit = text(values, "rateUnit", 1, 4, false);
        if (unit != null && !Set.of("HOUR", "DAY", "JOB").contains(unit)) {
            throw issue("rateUnit", "INVALID_VALUE");
        }
        requirePair(rate, "rateAmount", unit, "rateUnit");

        String city = text(values, "city", 1, 120, true);
        String area = text(values, "area", 1, 160, true);
        BigDecimal latitude = decimal(values, "latitude", 6, "-90", "90", true);
        BigDecimal longitude = decimal(values, "longitude", 6, "-180", "180", true);
        requirePair(latitude, "latitude", longitude, "longitude");
        BigDecimal radius = decimal(values, "serviceRadiusKm", 2, "0", "200", false);
        return new ProfileUpdate(bio, experience, rate, unit, city, area, latitude, longitude, radius,
                skillIds(values.get("skillIds")));
    }

    private static String text(Map<String, Value> values, String field, int min, int max, boolean trim) {
        Value value = values.get(field);
        if (value.isNull()) {
            return null;
        }
        if (value.token() != JsonToken.VALUE_STRING) {
            throw issue(field, "INVALID_TYPE");
        }
        return WorkerRequests.text(value.node().textValue(), field, min, max, trim);
    }

    private static int experience(Value value) {
        String field = "experienceYears";
        if (value.token() != JsonToken.VALUE_NUMBER_INT) {
            throw issue(field, "INVALID_TYPE");
        }
        try {
            int years = Integer.parseInt(value.number());
            if (years >= 0 && years <= 80) {
                return years;
            }
        } catch (NumberFormatException ignored) {
            // Out of integer range.
        }
        throw issue(field, "INVALID_VALUE");
    }

    private static Set<Long> skillIds(Value value) {
        if (value.token() != JsonToken.START_ARRAY) {
            throw issue("skillIds", "INVALID_TYPE");
        }
        Set<Long> ids = new HashSet<>();
        for (JsonNode item : value.node()) {
            if (!item.isTextual()) {
                throw issue("skillIds", "INVALID_TYPE");
            }
            ids.add(WorkerRequests.positiveId(item.textValue(), "skillIds"));
        }
        return ids;
    }
}
