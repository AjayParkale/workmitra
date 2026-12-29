package com.workmitra.common;

import static com.workmitra.worker.dto.WorkerRequests.issue;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class StrictJson {
    private static final Pattern PLAIN_DECIMAL = Pattern.compile("-?[0-9]+(?:\\.[0-9]+)?");

    private final ObjectMapper mapper;
    private final ObjectReader fieldReader;

    public StrictJson(ObjectMapper mapper) {
        this.mapper = mapper;
        this.fieldReader = mapper.reader().without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public Map<String, Value> readObject(byte[] body, List<String> fields) {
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
        if (!fields.containsAll(values.keySet())) {
            throw issue(null, "UNEXPECTED_FIELD");
        }
        return values;
    }

    public static BigDecimal decimal(Map<String, Value> values, String field, int scale, String min, String max,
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

    public static void requirePair(Object first, String firstField, Object second, String secondField) {
        if ((first == null) != (second == null)) {
            throw issue(first == null ? firstField : secondField, "INVALID_VALUE");
        }
    }

    public record Value(JsonToken token, String number, JsonNode node) {
        public boolean isNull() {
            return token == JsonToken.VALUE_NULL;
        }
    }
}
