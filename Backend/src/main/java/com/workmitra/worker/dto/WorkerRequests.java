package com.workmitra.worker.dto;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.dto.WorkerResponses.Pagination;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class WorkerRequests {
    private static final Pattern POSITIVE_INTEGER = Pattern.compile("[1-9][0-9]{0,18}");
    private static final Pattern EDGE_WHITESPACE = Pattern.compile("(?U)^\\s++|(?<!\\s)\\s++\\z");
    private static final Set<String> CATALOG_KEYS = Set.of("page", "pageSize", "categoryId");
    private static final Set<String> DISCOVERY_KEYS = Set.of(
            "page", "pageSize", "categoryId", "skillId", "city", "area", "q", "verifiedOnly");

    private WorkerRequests() {}

    public record Paging(int page, int pageSize) {
        public long offset() {
            return (page - 1L) * pageSize;
        }

        public <T> Page<T> result(List<T> items, long total) {
            return new Page<>(items, new Pagination(page, pageSize, total, Math.ceilDiv(total, pageSize)));
        }
    }

    public record CatalogQuery(Paging paging, Long categoryId) {}

    public record DiscoveryQuery(Paging paging, Long categoryId, Long skillId, String city, String area,
            String q, boolean verifiedOnly) {}

    public record ProfileUpdate(String bio, int experienceYears, BigDecimal rateAmount, String rateUnit,
            String city, String area, BigDecimal latitude, BigDecimal longitude, BigDecimal serviceRadiusKm,
            Set<Long> skillIds) {}

    public static CatalogQuery catalog(Map<String, String[]> parameters) {
        checkQuery(parameters, CATALOG_KEYS);
        return new CatalogQuery(paging(parameters), optionalId(parameters, "categoryId"));
    }

    public static DiscoveryQuery discovery(Map<String, String[]> parameters) {
        checkQuery(parameters, DISCOVERY_KEYS);
        return new DiscoveryQuery(paging(parameters), optionalId(parameters, "categoryId"),
                optionalId(parameters, "skillId"), optionalText(parameters, "city", 120),
                optionalText(parameters, "area", 160), optionalText(parameters, "q", 120),
                verifiedOnly(parameters));
    }

    public static void noBody(HttpServletRequest request) {
        try {
            if (request.getInputStream().read() == -1) return;
        } catch (IOException failure) {
            throw issue(null, "INVALID_JSON");
        }
        throw issue(null, "UNEXPECTED_FIELD");
    }

    public static void noQuery(Map<String, String[]> parameters) {
        checkQuery(parameters, Set.of());
    }

    public static Paging pagination(Map<String, String[]> parameters) {
        checkQuery(parameters, Set.of("page", "pageSize"));
        return paging(parameters);
    }

    public static long positiveId(String value, String field) {
        if (!POSITIVE_INTEGER.matcher(value).matches()) {
            throw issue(field, "INVALID_VALUE");
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException failure) {
            throw issue(field, "INVALID_VALUE");
        }
    }

    public static String text(String value, String field, int min, int max, boolean trim) {
        String normalized = trim ? EDGE_WHITESPACE.matcher(value).replaceAll("") : value;
        int length = normalized.codePointCount(0, normalized.length());
        if (length < min || length > max || normalized.indexOf(0) >= 0
                || !StandardCharsets.UTF_8.newEncoder().canEncode(normalized)) {
            throw issue(field, "INVALID_VALUE");
        }
        return normalized;
    }

    public static ApiException issue(String field, String code) {
        return ApiException.validation(List.of(new FieldIssue(field, code)));
    }

    private static void checkQuery(Map<String, String[]> parameters, Set<String> allowed) {
        parameters.forEach((key, values) -> {
            if (!allowed.contains(key)) {
                throw issue(null, "UNEXPECTED_FIELD");
            }
            if (values.length != 1) {
                throw issue(key, "INVALID_VALUE");
            }
        });
    }

    private static Paging paging(Map<String, String[]> parameters) {
        return new Paging(pageValue(parameters, "page", 1, Integer.MAX_VALUE),
                pageValue(parameters, "pageSize", 20, 100));
    }

    private static int pageValue(Map<String, String[]> parameters, String field, int fallback, int max) {
        String value = first(parameters, field);
        if (value == null) {
            return fallback;
        }
        long parsed = positiveId(value, field);
        if (parsed > max) {
            throw issue(field, "INVALID_VALUE");
        }
        return (int) parsed;
    }

    private static Long optionalId(Map<String, String[]> parameters, String field) {
        String value = first(parameters, field);
        return value == null ? null : positiveId(value, field);
    }

    private static String optionalText(Map<String, String[]> parameters, String field, int max) {
        String value = first(parameters, field);
        return value == null ? null : text(value, field, 1, max, true);
    }

    private static boolean verifiedOnly(Map<String, String[]> parameters) {
        String value = first(parameters, "verifiedOnly");
        if (value == null || value.equals("false")) {
            return false;
        }
        if (value.equals("true")) {
            return true;
        }
        throw issue("verifiedOnly", "INVALID_VALUE");
    }

    private static String first(Map<String, String[]> parameters, String field) {
        String[] values = parameters.get(field);
        return values == null ? null : values[0];
    }
}
