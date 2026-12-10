package com.workmitra.worker.dto;

import static com.workmitra.worker.dto.WorkerRequests.issue;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.workmitra.worker.dto.WorkerRequests.ProfileUpdate;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ProfileUpdateReader {
    private static final List<String> FIELDS = List.of("bio", "experienceYears", "rateAmount", "rateUnit",
            "city", "area", "latitude", "longitude", "serviceRadiusKm", "skillIds");
    private static final Set<String> NULLABLE = Set.of("bio", "rateAmount", "rateUnit", "latitude", "longitude");
    private static final Pattern PLAIN_DECIMAL = Pattern.compile("-?[0-9]+(?:\\.[0-9]+)?");

    private final ObjectMapper mapper;
    private final ObjectReader fieldReader;

    public ProfileUpdateReader(ObjectMapper mapper) {
        this.mapper = mapper;
        this.fieldReader = mapper.reader().without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public ProfileUpdate read(byte[] body) {
        Map<String, Value> values = readObject(body);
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

    private Map<String, Value> readObject(byte[] body) {
        if (body == null) {
            throw issue(null, "INVALID_JSON");
        }
        Map<String, Value> values = new HashMap<>();
        try (JsonParser parser = mapper.getFactory().createParser(body)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw issue(null, "INVALID_JSON");
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                JsonToken token = parser.nextToken();
                if (token == null) {
                    throw issue(null, "INVALID_JSON");
                }
                // Retain numeric lexemes so exponent notation and trailing zeroes remain visible.
                Value value = token.isNumeric() ? new Value(token, parser.getText(), null)
                        : new Value(token, null, fieldReader.readTree(parser));
                values.put(field, value);
            }
            if (parser.currentToken() != JsonToken.END_OBJECT || parser.nextToken() != null) {
                throw issue(null, "INVALID_JSON");
            }
        } catch (IOException failure) {
            throw issue(null, "INVALID_JSON");
        }
        if (!FIELDS.containsAll(values.keySet())) {
            throw issue(null, "UNEXPECTED_FIELD");
        }
        return values;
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

    private static BigDecimal decimal(Map<String, Value> values, String field, int scale, String min, String max,
            boolean inclusiveMin) {
        Value value = values.get(field);
        if (value.isNull()) {
            return null;
        }
        if (!value.token().isNumeric()) {
            throw issue(field, "INVALID_TYPE");
        }
        if (!PLAIN_DECIMAL.matcher(value.number()).matches()) {
            throw issue(field, "INVALID_VALUE");
        }
        BigDecimal number = new BigDecimal(value.number());
        int compareMin = number.compareTo(new BigDecimal(min));
        if (number.scale() > scale || compareMin < 0 || (!inclusiveMin && compareMin == 0)
                || number.compareTo(new BigDecimal(max)) > 0) {
            throw issue(field, "INVALID_VALUE");
        }
        return number;
    }

    private static void requirePair(Object first, String firstField, Object second, String secondField) {
        if ((first == null) != (second == null)) {
            throw issue(first == null ? firstField : secondField, "INVALID_VALUE");
        }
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

    private record Value(JsonToken token, String number, JsonNode node) {
        boolean isNull() {
            return token == JsonToken.VALUE_NULL;
        }
    }
}
