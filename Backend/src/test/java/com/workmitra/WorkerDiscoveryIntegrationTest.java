package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.repository.AccountRepository.Status;
import com.workmitra.auth.security.JwtTokens;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:auth-integration.properties")
class WorkerDiscoveryIntegrationTest {
    private static final String SKILLS = "/api/v1/skills";
    private static final String WORKERS = "/api/v1/workers";
    private static final String ME = WORKERS + "/me";
    private static final String PROFILE_JSON = """
            {"bio":"Service description","experienceYears":4,"rateAmount":450.00,"rateUnit":"JOB",
             "city":" Pune ","area":" Kothrud ","latitude":18.507400,"longitude":73.807700,
             "serviceRadiusKm":10.00,"skillIds":%s}
            """;

    private static TestDatabase database;
    private long nextUser = 100;

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtTokens tokens;
    @Value("${JWT_SECRET}") private String signingKey;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry properties) throws SQLException {
        database = TestDatabase.fromEnvironment();
        properties.add("spring.datasource.url", database::url);
        properties.add("spring.datasource.username", database::username);
        properties.add("spring.datasource.password", database::password);
        properties.add("spring.datasource.hikari.schema", database::schema);
        properties.add("spring.flyway.url", database::url);
        properties.add("spring.flyway.user", database::username);
        properties.add("spring.flyway.password", database::password);
        properties.add("spring.flyway.schemas", database::schema);
        properties.add("spring.flyway.default-schema", database::schema);
    }

    @AfterAll
    static void removeSchema() throws SQLException {
        if (database != null) {
            database.dropSchema();
        }
    }

    @BeforeEach
    void resetFixtures() {
        jdbc.update("DELETE FROM worker_skills");
        jdbc.update("DELETE FROM worker_profiles");
        jdbc.update("DELETE FROM users");
        jdbc.update("UPDATE service_categories SET is_active = true");
        jdbc.update("UPDATE skills SET is_active = true");
    }

    @Test
    void catalogPaginatesAndFiltersActiveSkillsInOrder() throws Exception {
        String home = categoryId("home-services");
        mvc.perform(get(SKILLS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagination.page").value(1))
                .andExpect(jsonPath("$.pagination.pageSize").value(20))
                .andExpect(jsonPath("$.pagination.totalItems").value(8))
                .andExpect(jsonPath("$.pagination.totalPages").value(1))
                .andExpect(jsonPath("$.items[*].name").value(contains("Harvesting", "Sowing", "Weeding",
                        "Cleaning", "Electrical", "Painting", "Plumbing", "Repair")))
                .andExpect(jsonPath("$.items[0].skillId").value(skillId("Harvesting")))
                .andExpect(jsonPath("$.items[0].category.categoryId").value(categoryId("agriculture")))
                .andExpect(jsonPath("$.items[0].category.name").value("Agriculture"))
                .andExpect(jsonPath("$.items[0].category.slug").value("agriculture"));
        mvc.perform(get(SKILLS).param("categoryId", home).param("pageSize", "2").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name").value(contains("Painting", "Plumbing")))
                .andExpect(jsonPath("$.pagination.totalItems").value(5))
                .andExpect(jsonPath("$.pagination.totalPages").value(3));
        mvc.perform(get(SKILLS).param("page", "2147483647").param("pageSize", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.pagination.totalItems").value(8));
        deactivate("skills", skillId("Electrical"));
        deactivate("service_categories", home);
        mvc.perform(get(SKILLS).param("categoryId", home)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.pagination.totalPages").value(0));
        mvc.perform(get(SKILLS).param("categoryId", Long.toString(Long.MAX_VALUE))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        jdbc.update("UPDATE service_categories SET is_active = true");
        mvc.perform(get(SKILLS).param("categoryId", home)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name").value(contains("Cleaning", "Painting", "Plumbing", "Repair")));
    }

    @Test
    void directoryCountsEachWorkerOnceAndPaginatesByNameAndNumericProfileId() throws Exception {
        String plumbing = skillId("Plumbing");
        String electrical = skillId("Electrical");
        addWorker(10, "same name", "WORKER", "ACTIVE", "PENDING", plumbing);
        addWorker(2, "Same Name", "WORKER", "ACTIVE", "UNVERIFIED", plumbing, electrical);
        addWorker(20, "Alpha Worker", "WORKER", "ACTIVE", "VERIFIED", electrical);
        addWorker(3, "Other City", "WORKER", "ACTIVE", "VERIFIED", plumbing);
        jdbc.update("UPDATE worker_profiles SET city = 'Mumbai' WHERE id = 3");
        addWorker(4, "Rejected Worker", "WORKER", "ACTIVE", "REJECTED", plumbing);
        addWorker(5, "Suspended Worker", "WORKER", "SUSPENDED", "VERIFIED", plumbing);
        addWorker(6, "Deactivated Worker", "WORKER", "DEACTIVATED", "VERIFIED", plumbing);
        addWorker(7, "Other Role", "CUSTOMER", "ACTIVE", "VERIFIED", plumbing);
        addWorker(8, "Incomplete Worker", "WORKER", "ACTIVE", "VERIFIED");

        mvc.perform(get(WORKERS).param("categoryId", categoryId("home-services")).param("city", " pUNe ")
                        .param("area", " kOtHRuD ").param("pageSize", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].workerId").value(contains("20", "2")))
                .andExpect(jsonPath("$.items[*].verificationStatus").value(contains("VERIFIED", "UNVERIFIED")))
                .andExpect(jsonPath("$.items[1].skills[*].name").value(contains("Electrical", "Plumbing")))
                .andExpect(jsonPath("$.pagination.totalItems").value(3))
                .andExpect(jsonPath("$.pagination.totalPages").value(2));
        mvc.perform(get(WORKERS).param("city", "Pune").param("pageSize", "2").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].workerId").value(contains("10")))
                .andExpect(jsonPath("$.items[0].verificationStatus").value("PENDING"));
        mvc.perform(get(WORKERS).param("city", "Pune").param("pageSize", "2").param("page", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.pagination.totalItems").value(3));
        mvc.perform(get(WORKERS).param("city", "Pune").param("verifiedOnly", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[*].workerId").value(contains("20")));
        mvc.perform(get(WORKERS)).andExpect(status().isOk()).andExpect(jsonPath("$.pagination.pageSize").value(20))
                .andExpect(jsonPath("$.pagination.totalItems").value(4));
        for (long id : new long[] {4, 5, 6, 7, 8, Long.MAX_VALUE}) {
            notFound(mvc.perform(get(WORKERS + "/" + id)));
        }
    }

    @Test
    void discoveryMatchesFiltersOnTheSameAssignmentAndSearchesLiterally() throws Exception {
        String plumbing = skillId("Plumbing");
        String harvesting = skillId("Harvesting");
        String home = categoryId("home-services");
        String agriculture = categoryId("agriculture");
        addWorker(1, "A%_Name", "WORKER", "ACTIVE", "UNVERIFIED", plumbing, harvesting);
        addWorker(2, "AXXName", "WORKER", "ACTIVE", "VERIFIED", plumbing);
        mvc.perform(get(WORKERS).param("q", " %_nAmE "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[*].workerId").value(contains("1")));
        mvc.perform(get(WORKERS).param("categoryId", home).param("q", "harvest"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(WORKERS).param("categoryId", home).param("skillId", harvesting))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pagination.totalItems").value(0));
        mvc.perform(get(WORKERS).param("skillId", Long.toString(Long.MAX_VALUE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(WORKERS).param("categoryId", agriculture).param("skillId", harvesting)
                        .param("q", "cultu").param("verifiedOnly", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].workerId").value(contains("1")))
                .andExpect(jsonPath("$.items[0].skills[*].skillId").value(contains(harvesting, plumbing)));
        mvc.perform(get(WORKERS).param("categoryId", home).param("skillId", plumbing).param("q", "%_"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[*].workerId").value(contains("1")));
    }

    @Test
    void publicReadsIgnoreInvalidExpiredAndValidTokensAndKeepPublicShape() throws Exception {
        String plumbing = skillId("Plumbing");
        long user = addWorker(1, "Private Contact", "WORKER", "ACTIVE", "PENDING", plumbing);
        jdbc.update("UPDATE worker_profiles SET latitude = 18.5, longitude = 73.9 WHERE id = 1");
        JsonNode publicDetail = body(mvc.perform(get(WORKERS + "/1")).andExpect(status().isOk()));
        assertThat(publicDetail.get("workerId").isTextual()).isTrue();
        assertThat(publicDetail.get("rating").isNull()).isTrue();
        assertThat(publicDetail.get("rateAmount").isNull()).isTrue();
        assertThat(publicDetail.get("rateUnit").isNull()).isTrue();
        assertThat(publicDetail.get("currencyCode").textValue()).isEqualTo("INR");
        assertThat(publicDetail.properties().stream().map(Map.Entry::getKey).toList())
                .containsExactlyInAnyOrder("workerId", "fullName", "bio", "experienceYears", "rateAmount",
                        "rateUnit", "currencyCode", "city", "area", "verificationStatus", "skills", "rating");
        JsonNode catalog = body(mvc.perform(get(SKILLS)).andExpect(status().isOk()));
        for (String token : List.of("invalid", expiredToken(user), token(user))) {
            assertThat(body(mvc.perform(get(SKILLS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk()))).isEqualTo(catalog);
            assertThat(body(mvc.perform(get(WORKERS).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())).at("/items/0")).isEqualTo(publicDetail);
            assertThat(body(mvc.perform(get(WORKERS + "/1").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk()))).isEqualTo(publicDetail);
        }
    }

    @Test
    void protectsBothOwnerMethodsUsingCurrentAccountAndSupportsPutPreflight() throws Exception {
        long user = addWorker(1, "Worker Account", "WORKER", "ACTIVE", "UNVERIFIED");
        String token = token(user);
        unauthorized(mvc.perform(get(ME)));
        unauthorized(mvc.perform(put(ME).contentType(MediaType.APPLICATION_JSON).content(profile())));
        for (String badToken : List.of("invalid", expiredToken(user), token(Long.MAX_VALUE))) {
            unauthorized(owner(badToken));
            unauthorized(save(badToken, profile()));
        }
        jdbc.update("UPDATE users SET role = 'CUSTOMER' WHERE id = ?", user);
        forbidden(owner(token), "FORBIDDEN");
        forbidden(save(token, profile()), "FORBIDDEN");
        jdbc.update("UPDATE users SET role = 'WORKER', account_status = 'SUSPENDED' WHERE id = ?", user);
        forbidden(owner(token), "ACCOUNT_INACTIVE");
        forbidden(save(token, profile()), "ACCOUNT_INACTIVE");

        jdbc.update("UPDATE users SET account_status = 'ACTIVE' WHERE id = ?", user);
        jdbc.update("DELETE FROM worker_profiles WHERE user_id = ?", user);
        notFound(owner(token));
        notFound(save(token, profile()));
        mvc.perform(options(ME)
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        containsString("PUT")));
    }

    @Test
    void ownerUpdatesNormalizeFieldsAndPreserveExistingSkillLinkTimestamps() throws Exception {
        String plumbing = skillId("Plumbing");
        String electrical = skillId("Electrical");
        String cleaning = skillId("Cleaning");
        long user = addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "PENDING", plumbing, electrical);
        addWorker(2, "Someone Else", "WORKER", "ACTIVE", "VERIFIED", electrical);
        jdbc.update("UPDATE worker_profiles SET updated_at = '2000-01-01 00:00:00+00' WHERE id = 1");
        jdbc.update("UPDATE worker_skills SET created_at = '2000-01-01 00:00:00+00' WHERE worker_id = 1");
        Instant originalTimestamp = linkCreatedAt(1, plumbing);
        String token = token(user);

        JsonNode saved = body(save(token, profile(plumbing, cleaning, plumbing)).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.workerId").value("1"))
                .andExpect(jsonPath("$.userId").value(Long.toString(user)))
                .andExpect(jsonPath("$.fullName").value("Owner Profile"))
                .andExpect(jsonPath("$.city").value("Pune"))
                .andExpect(jsonPath("$.area").value("Kothrud"))
                .andExpect(jsonPath("$.bio").value("Service description"))
                .andExpect(jsonPath("$.experienceYears").value(4))
                .andExpect(jsonPath("$.rateAmount").value(450.0))
                .andExpect(jsonPath("$.rateUnit").value("JOB"))
                .andExpect(jsonPath("$.latitude").value(18.5074))
                .andExpect(jsonPath("$.longitude").value(73.8077))
                .andExpect(jsonPath("$.serviceRadiusKm").value(10.0))
                .andExpect(jsonPath("$.verificationStatus").value("PENDING"))
                .andExpect(jsonPath("$.inactiveSkillIds").isEmpty())
                .andExpect(jsonPath("$.skillIds").value(contains(numericOrder(plumbing, cleaning).toArray(String[]::new)))));

        assertThat(body(owner(token).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")))).isEqualTo(saved);
        assertThat(linkCreatedAt(1, plumbing)).isEqualTo(originalTimestamp);
        assertThat(linkCreatedAt(1, cleaning)).isAfter(originalTimestamp);
        assertThat(jdbc.queryForObject("SELECT updated_at > ?::timestamptz FROM worker_profiles WHERE id = 1",
                Boolean.class, originalTimestamp.toString())).isTrue();
        assertThat(linkedSkills(1)).isEqualTo(numericOrder(plumbing, cleaning));
        assertThat(linkedSkills(2)).containsExactly(electrical);

        save(token, profile()).andExpect(status().isOk()).andExpect(jsonPath("$.skillIds").isEmpty());
        notFound(mvc.perform(get(WORKERS + "/1")));
    }

    @Test
    void inactiveSkillsAndCategoriesHidePublicDataButRemainVisibleToOwnerUntilRemoved() throws Exception {
        String plumbing = skillId("Plumbing");
        String harvesting = skillId("Harvesting");
        String home = categoryId("home-services");
        long user = addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "PENDING", plumbing, harvesting);
        String token = token(user);
        deactivate("skills", harvesting);
        mvc.perform(get(WORKERS + "/1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[*].skillId").value(contains(plumbing)));
        mvc.perform(get(WORKERS).param("skillId", harvesting))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        owner(token).andExpect(status().isOk())
                .andExpect(jsonPath("$.inactiveSkillIds").value(contains(harvesting)));
        deactivate("service_categories", home);
        notFound(mvc.perform(get(WORKERS + "/1")));
        mvc.perform(get(WORKERS)).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        owner(token).andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.skillIds").value(contains(numericOrder(plumbing, harvesting).toArray(String[]::new))))
                .andExpect(jsonPath("$.inactiveSkillIds").value(contains(numericOrder(plumbing, harvesting).toArray(String[]::new))));
        for (String invalid : List.of(plumbing, harvesting, Long.toString(Long.MAX_VALUE))) {
            issue(save(token, profile(invalid)), "skillIds", "INVALID_VALUE");
        }
        assertThat(linkedSkills(1)).isEqualTo(numericOrder(plumbing, harvesting));
        jdbc.update("UPDATE worker_profiles SET verification_status = 'REJECTED' WHERE id = 1");
        save(token, profile()).andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("REJECTED"))
                .andExpect(jsonPath("$.inactiveSkillIds").isEmpty());
        owner(token).andExpect(status().isOk()).andExpect(jsonPath("$.skillIds").isEmpty());
    }

    @Test
    void validatesQueryParametersAndPathIds() throws Exception {
        issue(mvc.perform(get(SKILLS).param("page", "1", "2")), "page", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("skillId", "1", "1")), "skillId", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("pageSize", "101")), "pageSize", "INVALID_VALUE");
        issue(mvc.perform(get(SKILLS).param("page", "2147483648")), "page", "INVALID_VALUE");
        issue(mvc.perform(get(SKILLS).param("page", "01")), "page", "INVALID_VALUE");
        issue(mvc.perform(get(SKILLS).param("categoryId", "0")), "categoryId", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("skillId", "9223372036854775808")), "skillId", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("verifiedOnly", "True")), "verifiedOnly", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("city", " ")), "city", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("area", "a".repeat(161))), "area", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("q", "abc" + (char) 0)), "q", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS).param("Page", "1")), null, "UNEXPECTED_FIELD");
        issue(mvc.perform(get(WORKERS + "/010")), "workerId", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS + "/9223372036854775808")), "workerId", "INVALID_VALUE");
        issue(mvc.perform(get(WORKERS + "/1").param("page", "1")), null, "UNEXPECTED_FIELD");
        issue(mvc.perform(get(SKILLS).content("{}")), null, "INVALID_JSON");

        long user = addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "UNVERIFIED");
        String token = token(user);
        issue(mvc.perform(get(ME).param("page", "1").header(HttpHeaders.AUTHORIZATION, bearer(token))),
                null, "UNEXPECTED_FIELD");
        issue(mvc.perform(put(ME).param("page", "1").header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(profile())), null, "UNEXPECTED_FIELD");
    }

    @Test
    void validatesExactJsonAndNumericPrecisionBeforeWriting() throws Exception {
        long user = addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "UNVERIFIED");
        String token = token(user);
        issue(save(token, "{"), null, "INVALID_JSON");
        issue(save(token, profile() + "{}"), null, "INVALID_JSON");
        issue(save(token, profile().replace("\"experienceYears\":4", "\"experienceYears\":0,\"experienceYears\":4")),
                null, "INVALID_JSON");
        issue(save(token, profile().replace("\"bio\":", "\"unknown\":")), null, "UNEXPECTED_FIELD");
        issue(save(token, profile().replace("\"bio\":", "\"verificationStatus\":")), null, "UNEXPECTED_FIELD");
        invalidEdit(token, "\"bio\":\"Service description\",", "", "bio", "REQUIRED");
        invalidEdit(token, "Service description", "a".repeat(2001), "bio", "INVALID_VALUE");
        invalidEdit(token, "Service description", "Invalid" + (char) 92 + "u0000text", "bio", "INVALID_VALUE");
        invalidEdit(token, "\"experienceYears\":4", "\"experienceYears\":4.0", "experienceYears", "INVALID_TYPE");
        invalidEdit(token, "\"experienceYears\":4", "\"experienceYears\":81", "experienceYears", "INVALID_VALUE");
        invalidEdit(token, "450.00", "450.000", "rateAmount", "INVALID_VALUE");
        invalidEdit(token, "450.00", "4.5e2", "rateAmount", "INVALID_VALUE");
        invalidEdit(token, "450.00", "\"450.00\"", "rateAmount", "INVALID_TYPE");
        invalidEdit(token, "450.00", "10000000000", "rateAmount", "INVALID_VALUE");
        invalidEdit(token, "450.00", "0.00", "rateAmount", "INVALID_VALUE");
        invalidEdit(token, "450.00", "null", "rateAmount", "INVALID_VALUE");
        invalidEdit(token, "\"JOB\"", "null", "rateUnit", "INVALID_VALUE");
        invalidEdit(token, "\"JOB\"", "\"job\"", "rateUnit", "INVALID_VALUE");
        invalidEdit(token, "18.507400", "null", "latitude", "INVALID_VALUE");
        invalidEdit(token, "18.507400", "18.5074000", "latitude", "INVALID_VALUE");
        invalidEdit(token, "18.507400", "-90.000001", "latitude", "INVALID_VALUE");
        invalidEdit(token, "73.807700", "180.1", "longitude", "INVALID_VALUE");
        invalidEdit(token, "10.00", "0", "serviceRadiusKm", "INVALID_VALUE");
        invalidEdit(token, "10.00", "10.001", "serviceRadiusKm", "INVALID_VALUE");
        invalidEdit(token, "10.00", "200.01", "serviceRadiusKm", "INVALID_VALUE");
        invalidEdit(token, "[]", "[1]", "skillIds", "INVALID_TYPE");
        invalidEdit(token, "[]", "[null]", "skillIds", "INVALID_TYPE");
        issue(save(token, profile("01")), "skillIds", "INVALID_VALUE");
        assertThat(jdbc.queryForObject("SELECT experience_years FROM worker_profiles WHERE id = 1", Integer.class))
                .isZero();
        assertThat(linkedSkills(1)).isEmpty();

        String nullable = profile().replace("\"Service description\"", "null")
                .replace("450.00", "null").replace("\"JOB\"", "null").replace("18.507400", "null")
                .replace("73.807700", "null").replace("10.00", "200.00");
        var saved = body(save(token, nullable).andExpect(status().isOk()));
        for (String field : List.of("bio", "rateAmount", "rateUnit", "latitude", "longitude")) {
            assertThat(saved.get(field).isNull()).isTrue();
        }
    }

    @Test
    void concurrentSavesReturnCompleteAndIndependentReplacements() throws Exception {
        String retained = skillId("Plumbing");
        String firstSkill = skillId("Electrical");
        String secondSkill = skillId("Harvesting");
        String token = token(addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "VERIFIED", retained));
        jdbc.update("UPDATE worker_skills SET created_at = '2000-01-01 00:00:00+00' WHERE worker_id = 1");
        Instant originalTimestamp = linkCreatedAt(1, retained);
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentSave(barrier, token, "First", retained, firstSkill));
            var second = executor.submit(() -> concurrentSave(barrier, token, "Second", retained, secondSkill));
            JsonNode firstProfile = first.get(15, TimeUnit.SECONDS);
            JsonNode secondProfile = second.get(15, TimeUnit.SECONDS);
            assertThat(firstProfile.get("area").textValue()).isEqualTo("First");
            assertThat(secondProfile.get("area").textValue()).isEqualTo("Second");
            assertThat(ids(firstProfile)).isEqualTo(numericOrder(retained, firstSkill));
            assertThat(ids(secondProfile)).isEqualTo(numericOrder(retained, secondSkill));
            JsonNode committed = body(owner(token).andExpect(status().isOk()));
            assertThat(committed).isIn(firstProfile, secondProfile);
            assertThat(linkedSkills(1)).isEqualTo(ids(committed));
        }
        assertThat(linkCreatedAt(1, retained)).isEqualTo(originalTimestamp);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void saveRechecksCatalogActivityAfterConcurrentDeactivation(boolean category) throws Exception {
        String plumbing = skillId("Plumbing");
        String token = token(addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "VERIFIED"));
        String deactivationSql = category ? "UPDATE service_categories SET is_active = false WHERE id = ?"
                : "UPDATE skills SET is_active = false WHERE id = ?";
        String id = category ? categoryId("home-services") : plumbing;

        try (var executor = Executors.newSingleThreadExecutor(); var deactivation = database.connect()) {
            deactivation.setSchema(database.schema());
            deactivation.setAutoCommit(false);
            try (var update = deactivation.prepareStatement(deactivationSql)) {
                update.setLong(1, Long.parseLong(id));
                assertThat(update.executeUpdate()).isEqualTo(1);
                int blocker = deactivation.unwrap(org.postgresql.PGConnection.class).getBackendPID();
                var save = executor.submit(() -> save(token, profile(plumbing)));
                awaitBlockedBy(blocker);
                deactivation.commit();
                issue(save.get(10, TimeUnit.SECONDS), "skillIds", "INVALID_VALUE");
            } finally {
                deactivation.rollback();
            }
        }
        assertThat(linkedSkills(1)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT experience_years FROM worker_profiles WHERE id = 1", Integer.class))
                .isZero();
    }

    private void awaitBlockedBy(int blocker) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                        WHERE datname = current_database() AND ? = ANY (pg_blocking_pids(pid)))
                    """, Boolean.class, blocker))) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Profile save did not wait for the catalog deactivation");
    }

    @Test
    void failedSkillInsertRollsBackProfileChangesAndRemovedLinks() throws Exception {
        String original = skillId("Plumbing");
        String rejected = skillId("Electrical");
        String token = token(addWorker(1, "Owner Profile", "WORKER", "ACTIVE", "VERIFIED", original));
        JsonNode before = body(owner(token).andExpect(status().isOk()));
        jdbc.execute("ALTER TABLE worker_skills ADD CONSTRAINT test_reject_skill CHECK (skill_id <> "
                + Long.parseLong(rejected) + ")");
        try {
            save(token, profile(rejected).replace("Kothrud", "Changed"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
            assertThat(body(owner(token).andExpect(status().isOk()))).isEqualTo(before);
        } finally {
            jdbc.execute("ALTER TABLE worker_skills DROP CONSTRAINT test_reject_skill");
        }
    }

    private JsonNode concurrentSave(CyclicBarrier barrier, String token, String area, String... skills) throws Exception {
        barrier.await(10, TimeUnit.SECONDS);
        return body(save(token, profile(skills).replace("Kothrud", area)).andExpect(status().isOk()));
    }

    private static List<String> ids(JsonNode profile) {
        List<String> ids = new ArrayList<>();
        profile.get("skillIds").forEach(value -> ids.add(value.textValue()));
        return ids;
    }

    private long addWorker(long workerId, String name, String role, String status, String verification, String... skills) {
        long user = nextUser++;
        jdbc.update("""
                INSERT INTO users (id, full_name, email, phone_e164, password_hash, role, account_status)
                OVERRIDING SYSTEM VALUE VALUES (?, ?, ?, ?, '01234567890123456789', ?, ?)
                """, user, name, "worker" + user + "@example.test", "+9198765" + String.format(Locale.ROOT, "%05d", user), role, status);
        jdbc.update("""
                INSERT INTO worker_profiles (id, user_id, city, area, verification_status)
                OVERRIDING SYSTEM VALUE VALUES (?, ?, 'Pune', 'Kothrud', ?)
                """, workerId, user, verification);
        for (String skill : skills) {
            jdbc.update("INSERT INTO worker_skills (worker_id, skill_id) VALUES (?, ?)", workerId, Long.parseLong(skill));
        }
        return user;
    }

    private String skillId(String name) {
        return jdbc.queryForObject("SELECT id::text FROM skills WHERE name = ?", String.class, name);
    }

    private String categoryId(String slug) {
        return jdbc.queryForObject("SELECT id::text FROM service_categories WHERE slug = ?", String.class, slug);
    }

    private void deactivate(String table, String id) {
        jdbc.update("UPDATE " + table + " SET is_active = false WHERE id = ?", Long.parseLong(id));
    }

    private Instant linkCreatedAt(long worker, String skill) {
        return jdbc.queryForObject("SELECT created_at FROM worker_skills WHERE worker_id = ? AND skill_id = ?",
                (row, index) -> row.getTimestamp(1).toInstant(), worker, Long.parseLong(skill));
    }

    private List<String> linkedSkills(long worker) {
        return jdbc.queryForList("SELECT skill_id::text FROM worker_skills WHERE worker_id = ? ORDER BY skill_id",
                String.class, worker);
    }

    private static List<String> numericOrder(String... ids) {
        return List.of(ids).stream().sorted(Comparator.comparingLong(Long::parseLong)).toList();
    }

    private String token(long user) {
        return tokens.issue(new Identity(user, Role.WORKER, Status.ACTIVE)).accessToken();
    }

    private String expiredToken(long user) throws Exception {
        Instant expired = Instant.now().minusSeconds(5);
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(user)).claim("role", "WORKER")
                .issueTime(Date.from(expired.minusSeconds(3600))).expirationTime(Date.from(expired)).build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(Base64.getDecoder().decode(signingKey)));
        return jwt.serialize();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private String profile(String... skills) throws Exception {
        return PROFILE_JSON.formatted(json.writeValueAsString(skills));
    }

    private ResultActions save(String token, String request) throws Exception {
        return mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(request));
    }

    private ResultActions owner(String token) throws Exception {
        return mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private void invalidEdit(String token, String oldValue, String newValue, String field, String code) throws Exception {
        issue(save(token, profile().replace(oldValue, newValue)), field, code);
    }

    private static void issue(ResultActions result, String field, String code) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.message").value("Invalid request."))
                .andExpect(jsonPath("$.error.details[0].field").value(field))
                .andExpect(jsonPath("$.error.details[0].code").value(code));
    }

    private static void notFound(ResultActions result) throws Exception {
        result.andExpect(status().isNotFound()).andExpect(content().json("""
                {"error":{"code":"WORKER_NOT_FOUND","message":"Worker profile not found.","details":[]}}
                """));
    }

    private static void unauthorized(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    private static void forbidden(ResultActions result, String code) throws Exception {
        result.andExpect(status().isForbidden()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.error.code").value(code));
    }
}
