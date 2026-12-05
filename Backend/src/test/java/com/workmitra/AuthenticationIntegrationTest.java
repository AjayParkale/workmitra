package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:auth-integration.properties")
@Import(AuthenticationIntegrationTest.WorkerOnlyEndpoint.class)
class AuthenticationIntegrationTest {
    private static final String CUSTOMER = "/api/v1/auth/register/customer";
    private static final String WORKER = "/api/v1/auth/register/worker";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String ME = "/api/v1/users/me";
    private static final String WORKER_ONLY = "/api/v1/test/worker-only";
    private static final String PASSWORD = "test-only-password";
    private static final String EMAIL = "person@example.test";
    private static final String PHONE = "9876543210";

    private static TestDatabase database;

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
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
    void clearAccounts() {
        jdbc.update("DELETE FROM worker_profiles");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void registersCustomerAndReturnsOnlyTheToken() throws Exception {
        String token = accessToken(customer(" PERSON@EXAMPLE.TEST ", "+91-9876543210"), 201);
        String response = currentAccount(token).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.fullName").value("Example Person"))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value("+919876543210"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.workerProfile").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, EMAIL);
        assertThat(hash).startsWith("$2");
        assertThat(encoder.matches(PASSWORD, hash)).isTrue();
        assertThat(response).doesNotContain(hash, PASSWORD, "password_hash", "passwordHash");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM worker_profiles", Integer.class)).isZero();

        SignedJWT jwt = SignedJWT.parse(token);
        var claims = jwt.getJWTClaimsSet();
        assertThat(jwt.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
        assertThat(claims.getClaims().keySet()).containsExactlyInAnyOrder("sub", "role", "iat", "exp");
        assertThat(claims.getSubject()).isEqualTo(json.readTree(response).get("id").textValue());
        assertThat(claims.getStringClaim("role")).isEqualTo("CUSTOMER");
        assertThat(claims.getExpirationTime().toInstant().getEpochSecond() - claims.getIssueTime().toInstant().getEpochSecond())
                .isEqualTo(3600);
    }

    @Test
    void workerSignupCreatesLinkedProfileAndReturnsSummary() throws Exception {
        String token = accessToken(worker(" Pune ", " Kothrud "), 201);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM users u JOIN worker_profiles p ON p.user_id = u.id
                WHERE u.email = ? AND u.role = 'WORKER' AND p.verification_status = 'UNVERIFIED'
                  AND u.updated_at = u.created_at AND p.updated_at = p.created_at
                """, Integer.class, EMAIL)).isEqualTo(1);
        currentAccount(token).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("WORKER"))
                .andExpect(jsonPath("$.workerProfile.city").value("Pune"))
                .andExpect(jsonPath("$.workerProfile.area").value("Kothrud"))
                .andExpect(jsonPath("$.workerProfile.verificationStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void workerProfileFailureRollsBackUserInsert() throws Exception {
        jdbc.execute("ALTER TABLE worker_profiles ADD CONSTRAINT test_reject_city CHECK (city <> 'Blocked')");
        try {
            worker("Blocked", "Central").andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("test_reject_city"))));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, EMAIL)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM worker_profiles", Integer.class)).isZero();
            accessToken(worker("Pune", "Central"), 201);
        } finally {
            jdbc.execute("ALTER TABLE worker_profiles DROP CONSTRAINT test_reject_city");
        }
    }

    @Test
    void concurrentDuplicateRegistrationsAllowOnlyOneInsert() throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return customer(EMAIL, PHONE).andReturn().getResponse();
            });
            var second = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return customer(" PERSON@EXAMPLE.TEST ", "0" + PHONE).andReturn().getResponse();
            });
            var a = first.get(15, TimeUnit.SECONDS);
            var b = second.get(15, TimeUnit.SECONDS);
            assertThat(new int[] {a.getStatus(), b.getStatus()}).containsExactlyInAnyOrder(201, 409);
            var duplicate = a.getStatus() == 409 ? a : b;
            assertThat(json.readTree(duplicate.getContentAsString()).at("/error/code").textValue())
                    .isEqualTo("ACCOUNT_CONFLICT");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class)).isEqualTo(1);
    }

    @Test
    void duplicateNormalizedEmailAndPhoneReturnIdenticalConflict() throws Exception {
        accessToken(customer(EMAIL, PHONE), 201);
        String duplicateEmail = customer(" PERSON@EXAMPLE.TEST ", "9876543211")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("ACCOUNT_CONFLICT"))
                .andReturn().getResponse().getContentAsString();
        customer("other@example.test", "919876543210").andExpect(status().isConflict())
                .andExpect(content().json(duplicateEmail));
    }

    @Test
    void registrationValidatesPhoneAndBothPasswordLimits() throws Exception {
        invalidRegistration("eleven12345", PHONE, "password");
        invalidRegistration("é".repeat(37), PHONE, "password");
        invalidRegistration(PASSWORD, "+44 9876543210", "phone");
        invalidRegistration(PASSWORD, "5876543210", "phone");
        invalidRegistration(PASSWORD, "+91  9876543210", "phone");
        postJson(CUSTOMER, registration(EMAIL, PHONE, "é".repeat(36))).andExpect(status().isCreated());
        login(EMAIL, "é".repeat(36)).andExpect(status().isOk());
    }

    @Test
    void validatesExactJsonShapeWithoutReturningSubmittedValues() throws Exception {
        assertIssue("{", "INVALID_JSON");
        assertIssue("{}", "REQUIRED");
        assertIssue("{\"email\":null,\"password\":\"ignored\"}", "REQUIRED");
        assertIssue("{\"email\":42,\"password\":\"ignored\"}", "INVALID_TYPE");
        assertIssue("{\"email\":\"first\",\"email\":\"second\",\"password\":\"ignored\"}", "INVALID_JSON");
        assertIssue("{\"email\":\"first\",\"password\":\"ignored\",\"role\":\"ADMIN\"}", "UNEXPECTED_FIELD");
        assertIssue("{\"email\":\"first\",\"password\":\"ignored\"} {}", "INVALID_JSON");
        assertIssue("[]", "INVALID_JSON");
    }

    @Test
    void loginReturnsNewTokenAndGenericUnauthorizedForInvalidCredentials() throws Exception {
        accessToken(customer(EMAIL, PHONE), 201);
        String token = accessToken(login(" PERSON@EXAMPLE.TEST ", PASSWORD), 200);
        currentAccount(token).andExpect(status().isOk());
        String wrong = login(EMAIL, "incorrect-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"))
                .andReturn().getResponse().getContentAsString();
        login("unknown@example.test", PASSWORD).andExpect(status().isUnauthorized()).andExpect(content().json(wrong));
        login("invalid email", PASSWORD).andExpect(status().isUnauthorized()).andExpect(content().json(wrong));
        login(EMAIL, "short").andExpect(status().isUnauthorized()).andExpect(content().json(wrong));
    }

    @Test
    void inactiveLoginReportsStatusOnlyAfterCorrectPassword() throws Exception {
        accessToken(customer(EMAIL, PHONE), 201);
        for (String accountStatus : new String[] {"SUSPENDED", "DEACTIVATED"}) {
            jdbc.update("UPDATE users SET account_status = ? WHERE email = ?", accountStatus, EMAIL);
            login(EMAIL, PASSWORD).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCOUNT_INACTIVE"));
            login(EMAIL, "incorrect-password").andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
        }
    }

    @Test
    void rejectsMissingInvalidExpiredAndUnknownSubjectTokens() throws Exception {
        String token = accessToken(customer(EMAIL, PHONE), 201);
        expectUnauthorized(mvc.perform(get(ME)));
        expectUnauthorized(mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Basic dGVzdDp0ZXN0")));
        expectUnauthorized(currentAccount("invalid-token"));
        String alternateSignature = token.substring(0, token.lastIndexOf('.') + 1) + "invalid-signature";
        expectUnauthorized(currentAccount(alternateSignature));
        String id = SignedJWT.parse(token).getJWTClaimsSet().getSubject();
        expectUnauthorized(currentAccount(signedToken(id, Instant.now().minusSeconds(3601))));
        expectUnauthorized(currentAccount(signedToken("9223372036854775807", Instant.now().minusSeconds(1))));
        expectUnauthorized(mvc.perform(get("/login")));
    }

    @Test
    void suspendedAccountCannotReuseAToken() throws Exception {
        String token = accessToken(customer(EMAIL, PHONE), 201);
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE email = ?", EMAIL);
        currentAccount(token).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_INACTIVE"));
    }

    @Test
    void usesDatabaseRoleForResponseAndAccessDecision() throws Exception {
        String token = accessToken(worker("Pune", "Kothrud"), 201);
        mvc.perform(get(WORKER_ONLY).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isOk());
        jdbc.update("UPDATE users SET role = 'CUSTOMER' WHERE email = ?", EMAIL);
        currentAccount(token).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.workerProfile").doesNotExist());
        mvc.perform(get(WORKER_ONLY).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void allowsReactPreflightWithoutAuthentication() throws Exception {
        mvc.perform(options(ME)
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().exists(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS));
    }

    private ResultActions customer(String email, String phone) throws Exception {
        return postJson(CUSTOMER, registration(email, phone, PASSWORD));
    }

    private ResultActions worker(String city, String area) throws Exception {
        var fields = new java.util.HashMap<>(registration(EMAIL, PHONE, PASSWORD));
        fields.put("city", city);
        fields.put("area", area);
        return postJson(WORKER, fields);
    }

    private Map<String, String> registration(String email, String phone, String password) {
        return Map.of("fullName", " Example Person ", "email", email, "phone", phone, "password", password);
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson(LOGIN, Map.of("email", email, "password", password));
    }

    private ResultActions postJson(String url, Map<String, String> fields) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(fields)));
    }

    private String accessToken(ResultActions request, int expectedStatus) throws Exception {
        String body = request.andExpect(status().is(expectedStatus))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn().getResponse().getContentAsString();
        var token = json.readTree(body);
        assertThat(token.size()).isEqualTo(3);
        assertThat(body).doesNotContain(PASSWORD, "passwordHash", "password_hash");
        return token.get("accessToken").textValue();
    }

    private ResultActions currentAccount(String token) throws Exception {
        return mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private void invalidRegistration(String password, String phone, String field) throws Exception {
        postJson(CUSTOMER, registration(EMAIL, phone, password))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value(field))
                .andExpect(jsonPath("$.error.details[0].code").value("INVALID_VALUE"));
    }

    private void assertIssue(String body, String code) throws Exception {
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details[0].code").value(code))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("ignored"))));
    }

    private void expectUnauthorized(ResultActions request) throws Exception {
        request.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    private String signedToken(String subject, Instant issued) throws Exception {
        var claims = new JWTClaimsSet.Builder().subject(subject).claim("role", "CUSTOMER")
                .issueTime(Date.from(issued)).expirationTime(Date.from(issued.plusSeconds(3600))).build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(Base64.getDecoder().decode(signingKey)));
        return jwt.serialize();
    }

    @RestController
    static class WorkerOnlyEndpoint {
        @GetMapping(WORKER_ONLY)
        @PreAuthorize("hasRole('WORKER')")
        public Map<String, Boolean> workerOnly() {
            return Map.of("allowed", true);
        }
    }
}
