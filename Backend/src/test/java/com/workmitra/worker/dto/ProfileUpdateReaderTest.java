package com.workmitra.worker.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ProfileUpdateReaderTest {
    private static final String BODY = """
            {"bio":null,"experienceYears":80,"rateAmount":9999999999.99,"rateUnit":"DAY",
             "city":" Pune ","area":" Central ","latitude":-90.000000,"longitude":180.000000,
             "serviceRadiusKm":200.00,"skillIds":["9223372036854775807","2","2"]}
            """;
    private final ObjectMapper mapper = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final ProfileUpdateReader reader = new ProfileUpdateReader(mapper);

    @Test
    void keepsExactDecimalsAndDeduplicatesIds() {
        var profile = reader.read(BODY.getBytes(StandardCharsets.UTF_8));
        assertThat(profile.bio()).isNull();
        assertThat(profile.experienceYears()).isEqualTo(80);
        assertThat(profile.city()).isEqualTo("Pune");
        assertThat(profile.area()).isEqualTo("Central");
        assertThat(profile.rateAmount()).isEqualTo(new BigDecimal("9999999999.99"));
        assertThat(profile.latitude()).isEqualTo(new BigDecimal("-90.000000"));
        assertThat(profile.longitude()).isEqualTo(new BigDecimal("180.000000"));
        assertThat(profile.serviceRadiusKm()).isEqualTo(new BigDecimal("200.00"));
        assertThat(profile.skillIds()).containsExactlyInAnyOrder(Long.MAX_VALUE, 2L);
    }

    @Test
    void rejectsNonPlainOrOverscaleDecimalsEvenWithTrailingZeroes() {
        invalid(BODY.replace("200.00", "200.000"), "serviceRadiusKm", "INVALID_VALUE");
        invalid(BODY.replace("200.00", "2e2"), "serviceRadiusKm", "INVALID_VALUE");
        invalid(BODY.replace("-90.000000", "-90.0000000"), "latitude", "INVALID_VALUE");
    }

    @Test
    void rejectsDuplicateKeysAndMalformedObjectsWithoutChangingTheSharedMapper() {
        invalid(BODY.replace("\"bio\":null", "\"bio\":null,\"bio\":null"), null, "INVALID_JSON");
        invalid(BODY.replace("\"bio\":null", "\"bio\":{\"a\":1,\"a\":2}"), null, "INVALID_JSON");
        invalid(BODY.replace("\"bio\":null", "\"bio\":"), null, "INVALID_JSON");
        invalid("{\"bio\":", null, "INVALID_JSON");
        invalid(BODY + "{}", null, "INVALID_JSON");
        invalid(BODY.replace("\"bio\"", "\"verificationStatus\""), null, "UNEXPECTED_FIELD");
        assertThat(mapper.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)).isTrue();
    }

    private void invalid(String body, String field, String code) {
        ApiException error = assertThrows(ApiException.class,
                () -> reader.read(body.getBytes(StandardCharsets.UTF_8)));
        assertThat(error.response().error().details()).containsExactly(new FieldIssue(field, code));
    }
}
