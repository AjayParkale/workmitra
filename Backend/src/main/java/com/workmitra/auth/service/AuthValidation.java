package com.workmitra.auth.service;

import com.workmitra.auth.dto.AuthRequests.Registration;
import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class AuthValidation {
    private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern EMAIL = Pattern.compile(ATOM + "(?:\\." + ATOM + ")*@" + LABEL + "(?:\\." + LABEL + ")+");
    private static final Pattern PHONE = Pattern.compile("(?:0|\\+?91[ -]?)?([6-9][0-9]{9})");
    private static final Pattern EDGE_WHITESPACE = Pattern.compile("(?U)^\\s++|(?<!\\s)\\s++\\z");

    private AuthValidation() {}

    static Registration normalize(Registration request, boolean worker) {
        String fullName = trim(request.fullName());
        String email = normalizeEmail(request.email());
        var phone = PHONE.matcher(trim(request.phone()));
        String city = worker ? trim(request.city()) : null;
        String area = worker ? trim(request.area()) : null;
        boolean validPhone = phone.matches();

        List<FieldIssue> issues = new ArrayList<>();
        check(issues, "fullName", validText(fullName, 2, 120));
        check(issues, "email", validEmail(email));
        check(issues, "phone", validPhone);
        check(issues, "password", validPassword(request.password()));
        if (worker) {
            check(issues, "city", validText(city, 1, 120));
            check(issues, "area", validText(area, 1, 160));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }

        return new Registration(fullName, email, "+91" + phone.group(1), request.password(), city, area);
    }

    static String normalizeEmail(String email) {
        return trim(email).toLowerCase(Locale.ROOT);
    }

    static boolean validEmail(String email) {
        int separator = email.indexOf('@');
        return email.length() <= 254 && separator > 0 && separator <= 64 && EMAIL.matcher(email).matches();
    }

    static boolean validPassword(String password) {
        return password.length() <= 72 && length(password) >= 12
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static boolean validText(String value, int min, int max) {
        int length = length(value);
        return length >= min && length <= max && value.indexOf(0) < 0
                && StandardCharsets.UTF_8.newEncoder().canEncode(value);
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String trim(String value) {
        return EDGE_WHITESPACE.matcher(value).replaceAll("");
    }

    private static void check(List<FieldIssue> issues, String field, boolean valid) {
        if (!valid) {
            issues.add(new FieldIssue(field, "INVALID_VALUE"));
        }
    }
}
