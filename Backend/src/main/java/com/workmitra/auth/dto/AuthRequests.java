package com.workmitra.auth.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import java.util.ArrayList;
import java.util.List;

public final class AuthRequests {
    private static final List<String> CUSTOMER_FIELDS = List.of("fullName", "email", "phone", "password");
    private static final List<String> WORKER_FIELDS = List.of("fullName", "email", "phone", "password", "city", "area");

    private AuthRequests() {}

    public record Registration(String fullName, String email, String phone, String password, String city, String area) {}

    public record Login(String email, String password) {}

    public static Registration registration(JsonNode body, boolean worker) {
        checkFields(body, worker ? WORKER_FIELDS : CUSTOMER_FIELDS);
        return new Registration(body.get("fullName").textValue(), body.get("email").textValue(),
                body.get("phone").textValue(), body.get("password").textValue(),
                worker ? body.get("city").textValue() : null, worker ? body.get("area").textValue() : null);
    }

    public static Login login(JsonNode body) {
        checkFields(body, List.of("email", "password"));
        return new Login(body.get("email").textValue(), body.get("password").textValue());
    }

    private static void checkFields(JsonNode body, List<String> expected) {
        if (body == null || !body.isObject()) {
            throw ApiException.validation(List.of(new FieldIssue(null, "INVALID_JSON")));
        }

        List<FieldIssue> issues = new ArrayList<>();
        body.fieldNames().forEachRemaining(field -> {
            if (!expected.contains(field)) {
                issues.add(new FieldIssue(null, "UNEXPECTED_FIELD"));
            }
        });
        for (String field : expected) {
            JsonNode value = body.get(field);
            if (value == null || value.isNull()) {
                issues.add(new FieldIssue(field, "REQUIRED"));
            } else if (!value.isTextual()) {
                issues.add(new FieldIssue(field, "INVALID_TYPE"));
            }
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
    }
}
