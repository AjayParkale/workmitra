package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.repository.AccountRepository;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.security.JwtTokens;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:auth-integration.properties")
class BookingIntegrationTest {
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String REQUESTS = "/api/v1/service-requests";
    private static final String SCHEDULES = "/api/v1/workers/me/schedules";
    private static final String TIME_OFF = "/api/v1/workers/me/time-off";
    private static final String ACCEPT = "{\"decision\":\"ACCEPT\"}";
    private static final String APPROVE = "{\"decision\":\"APPROVE\"}";
    private static final String QUOTE = "{\"amount\":850.00,\"replacesQuotationId\":null}";
    private static final String CANCEL = "{\"reason\":\"  Changed plans  \"}";
    private static final AtomicInteger sequence = new AtomicInteger();
    private static TestDatabase database;

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtTokens tokens;
    @Autowired private AccountRepository accounts;
    private String customer;
    private String worker;
    private String outsider;
    private String workerId;
    private String requestId;
    private String booking;
    private String assignment;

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
    void setUp() throws Exception {
        customer = account(Role.CUSTOMER);
        outsider = account(Role.CUSTOMER);
        worker = account(Role.WORKER);
        long id = jdbc.queryForObject("""
                SELECT p.id FROM worker_profiles p JOIN users u ON u.id=p.user_id WHERE u.email=?
                """, Long.class, "person" + sequence.get() + "@example.test");
        workerId = Long.toString(id);
        jdbc.update("INSERT INTO worker_skills(worker_id,skill_id) SELECT ?,id FROM skills WHERE name='Plumbing'", id);
        jdbc.update("""
                INSERT INTO worker_schedules(worker_id,day_of_week,start_time,end_time)
                VALUES (?,1,'08:00','12:00'),(?,1,'12:00','24:00'),(?,2,'08:00','24:00')
                """, id, id, id);
        requestId = createRequest();
    }

    private String account(Role role) {
        int number = sequence.incrementAndGet();
        var user = accounts.createUser("Test Account", "person" + number + "@example.test",
                "+9198765%05d".formatted(number), "x".repeat(60), role);
        if (role == Role.WORKER) accounts.createWorkerProfile(user.id(), "Pune", "Central");
        return "Bearer " + tokens.issue(user).accessToken();
    }

    private JsonNode read(MockHttpServletRequestBuilder route, String bearer, int code) throws Exception {
        return json.readTree(mvc.perform(route.header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(status().is(code)).andReturn().getResponse().getContentAsByteArray());
    }

    private JsonNode send(String path, String bearer, String body, int code) throws Exception {
        return read(post(path).contentType(MediaType.APPLICATION_JSON).content(body), bearer, code);
    }

    private String createRequest() throws Exception {
        String skill = jdbc.queryForObject("SELECT id FROM skills WHERE name='Plumbing'", String.class);
        var created = send(REQUESTS, customer, """
                {"description":"Fix the kitchen pipe","skillId":"%s","workType":"HOME_SERVICE","workersRequired":1,
                "startAt":"2030-06-03T02:30:00Z","endAt":"2030-06-05T00:00:00+05:30",
                "dailyStartTime":"08:00","dailyEndTime":"24:00","address":"12 River Road",
                "latitude":18.500001,"longitude":73.800001,"budgetAmount":900.00}
                """.formatted(skill), 201);
        assertThat(created.path("dailyEndTime").asText()).isEqualTo("24:00");
        assertThat(created.path("status").asText()).isEqualTo("OPEN");
        assertThat(created.path("serviceRequestId").isTextual()).isTrue();
        return created.path("serviceRequestId").asText();
    }

    private String invitation(String id) {
        return """
                {"serviceRequestId":"%s","workerId":"%s"}
                """.formatted(id, workerId);
    }

    private String invite(String id) throws Exception {
        var detail = send(BOOKINGS, customer, invitation(id), 201);
        booking = BOOKINGS + "/" + detail.path("bookingId").asText();
        assignment = booking + "/assignments/" + detail.at("/assignments/0/assignmentId").asText();
        return assignment;
    }

    private JsonNode accept() throws Exception {
        return send(assignment + "/respond", worker, ACCEPT, 200);
    }

    private String propose(String body, int index) throws Exception {
        return send(assignment + "/quotations", worker, body, 201)
                .at("/assignments/0/quotations/" + index + "/quotationId").asText();
    }

    private JsonNode decide(String quote, String body) throws Exception {
        return send("/api/v1/quotations/" + quote + "/respond", customer, body, 200);
    }

    private JsonNode start() throws Exception {
        invite(requestId);
        accept();
        conflict(assignment + "/start", worker, "{}", "QUOTATION_REQUIRED");
        decide(propose(QUOTE, 0), APPROVE);
        return send(assignment + "/start", worker, "{}", 200);
    }

    private void conflict(String path, String bearer, String body, String code) throws Exception {
        assertThat(send(path, bearer, body, 409).at("/error/code").asText()).isEqualTo(code);
    }

    private String latestReport(JsonNode detail) {
        var events = detail.path("events");
        return events.get(events.size() - 2).path("eventId").asText();
    }

    private String confirm(String report) {
        return "{\"decision\":\"CONFIRM\",\"reportEventId\":\"" + report + "\"}";
    }

    @Test
    void authenticationAndRoleErrorsArePrivate() throws Exception {
        assertThat(read(get(BOOKINGS + "/mine"), "Bearer invalid", 401).at("/error/code").asText())
                .isEqualTo("UNAUTHORIZED");
        assertThat(send(BOOKINGS, worker, invitation(requestId), 403).at("/error/code").asText())
                .isEqualTo("FORBIDDEN");
        jdbc.update("UPDATE users SET account_status='SUSPENDED' WHERE id=(SELECT user_id FROM worker_profiles WHERE id=?)",
                Long.parseLong(workerId));
        assertThat(read(get(BOOKINGS + "/mine"), worker, 403).at("/error/code").asText())
                .isEqualTo("ACCOUNT_INACTIVE");
    }

    @Test
    void fullWorkflowHistoryAndPrivacy() throws Exception {
        invite(requestId);
        var invited = read(get(booking), worker, 200);
        for (String field : new String[]{"address","latitude","longitude","customerPhone","description"}) {
            assertThat(invited.at("/serviceRequest/" + field).isNull()).isTrue();
        }
        read(get(booking), outsider, 404);
        read(get(booking), account(Role.WORKER), 404);
        send(BOOKINGS, outsider, invitation(requestId), 404);
        send(booking + "/assignments/999999/respond", worker, ACCEPT, 404);
        send(booking + "/cancel", worker, CANCEL, 403);
        conflict(BOOKINGS, customer, invitation(requestId), "ACTIVE_BOOKING_EXISTS");
        var accepted = accept();
        assertThat(accepted.at("/serviceRequest/address").asText()).isEqualTo("12 River Road");
        assertThat(accepted.at("/serviceRequest/latitude").asDouble()).isEqualTo(18.500001);
        assertThat(accepted.at("/serviceRequest/customerPhone").asText()).startsWith("+91");
        assertThat(accepted.at("/serviceRequest/startAt").asText()).isEqualTo("2030-06-03T08:00:00+05:30");
        conflict(assignment + "/start", worker, "{}", "QUOTATION_REQUIRED");
        String quote = propose(QUOTE, 0);
        send("/api/v1/quotations/" + quote + "/respond", outsider, APPROVE, 404);
        decide(quote, APPROVE);
        var started = send(assignment + "/start", worker, "{}", 200);
        assertThat(started.at("/assignments/0/startedAt").asText()).endsWith("+05:30").isLessThan("2030");
        var report = send(assignment + "/complete", worker, "{\"completionNotes\":\"Fixed\"}", 200);
        assertThat(report.at("/assignments/0/completion/workerReportedAt").asText()).isLessThan("2030");
        conflict(booking + "/cancel", customer, CANCEL, "INVALID_BOOKING_STATE");
        var completed = send(assignment + "/completion/respond", customer, confirm(latestReport(report)), 200);
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.at("/assignments/0/completion/confirmationStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(completed.at("/assignments/0/reservedPeriod")).isEqualTo(accepted.at("/assignments/0/reservedPeriod"));
        assertThat(completed.path("events")).hasSize(12);
        assertThat(completed.path("events").findValuesAsText("eventType")).containsExactly(
                "BOOKING_CREATED", "INVITED", "RESPONDED", "ASSIGNMENT_CONFIRMED", "QUOTE_CHANGED",
                "QUOTE_CHANGED", "STARTED", "STARTED", "COMPLETION_REPORTED", "COMPLETION_REPORTED",
                "COMPLETION_CONFIRMED", "COMPLETION_CONFIRMED");
        assertThat(read(get(booking), customer, 200)).isEqualTo(completed);
        conflict(booking + "/cancel", worker, CANCEL, "INVALID_BOOKING_STATE");
        conflict(BOOKINGS, customer, invitation(requestId), "REQUEST_NOT_BOOKABLE");
        var history = read(get(BOOKINGS + "/mine").param("page","1").param("pageSize","1"), worker, 200);
        assertThat(history.at("/items/0/bookingId")).isEqualTo(completed.path("bookingId"));
        assertThat(read(get(BOOKINGS + "/mine"), outsider, 200).path("items")).isEmpty();
    }

    @Test
    void retriesPreserveRejectionCancellationAndPartialWork() throws Exception {
        invite(requestId);
        String first = booking;
        var rejected = send(assignment + "/respond", worker, "{\"decision\":\"REJECT\",\"reason\":\"Busy\"}", 200);
        assertThat(rejected.at("/assignments/0/responseStatus").asText()).isEqualTo("REJECTED");
        assertThat(rejected.at("/assignments/0/cancellationReason").isNull()).isTrue();
        conflict(assignment + "/respond", worker, ACCEPT, "INVALID_BOOKING_STATE");
        invite(requestId);
        send(booking + "/cancel", customer, CANCEL, 200);
        invite(requestId);
        accept();
        propose(QUOTE, 0);
        var cancelled = send(booking + "/cancel", worker, CANCEL, 200);
        assertThat(cancelled.at("/assignments/0/quotations/0/status").asText()).isEqualTo("WITHDRAWN");
        assertThat(cancelled.at("/serviceRequest/address").isNull()).isTrue();
        start();
        var partial = send(booking + "/cancel", customer, CANCEL, 200);
        assertThat(partial.at("/assignments/0/startedAt").isTextual()).isTrue();
        assertThat(partial.at("/assignments/0/reservedPeriod").isObject()).isTrue();
        invite(requestId);
        accept();
        assertThat(read(get(first), customer, 200).path("status").asText()).isEqualTo("REJECTED");
        var history = read(get(BOOKINGS + "/mine").param("page","2").param("pageSize","2"), customer, 200);
        assertThat(history.at("/pagination/totalItems").asInt()).isEqualTo(5);
        assertThat(history.at("/items/0/status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void revisionsDisputesAndStaleReports() throws Exception {
        var initial = start().at("/assignments/0/quotations/0");
        String first = initial.path("quotationId").asText();
        String revision = "{\"amount\":950,\"replacesQuotationId\":\"%s\"}";
        String second = propose(revision.formatted(first), 1);
        conflict(assignment + "/complete", worker, "{}", "QUOTATION_PENDING");
        decide(second, "{\"decision\":\"REJECT\"}");
        String third = propose(revision.formatted(second), 2);
        var prices = decide(third, APPROVE).at("/assignments/0/quotations");
        assertThat(prices.get(0).path("approvedAt")).isEqualTo(initial.path("approvedAt"));
        assertThat(prices.get(0).path("status").asText()).isEqualTo("SUPERSEDED");
        assertThat(prices.get(2).path("paymentStatus").asText()).isEqualTo("NOT_REPORTED");
        var report = send(assignment + "/complete", worker, "{\"completionNotes\":\"First\"}", 200);
        String old = latestReport(report);
        send(assignment + "/completion/respond", customer,
                "{\"decision\":\"DISPUTE\",\"reportEventId\":\"" + old + "\",\"reason\":\"Leak remains\"}", 200);
        var again = send(assignment + "/complete", worker, "{}", 200);
        assertThat(again.at("/assignments/0/completion/completionId")).isEqualTo(report.at("/assignments/0/completion/completionId"));
        assertThat(again.at("/assignments/0/completion/completionNotes").isNull()).isTrue();
        assertThat(again.at("/assignments/0/startedAt")).isEqualTo(report.at("/assignments/0/startedAt"));
        conflict(assignment + "/completion/respond", customer, confirm(old), "STALE_REPORT");
        send(assignment + "/completion/respond", customer, confirm(latestReport(again)), 200);
    }

    @Test
    void concurrentAcceptancesSerializeOnWorker() throws Exception {
        String one = invite(requestId);
        String two = invite(createRequest());
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = java.util.List.of(one, two).stream().map(path -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                var response = mvc.perform(post(path + "/respond").contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, worker).content(ACCEPT)).andReturn().getResponse();
                return response.getStatus() == 200 ? "ACCEPTED"
                        : json.readTree(response.getContentAsByteArray()).at("/error/code").asText();
            })).toList();
            assertThat(java.util.List.of(results.get(0).get(20, TimeUnit.SECONDS), results.get(1).get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("ACCEPTED", "BOOKING_CONFLICT");
        }
        conflict(BOOKINGS, customer, invitation(createRequest()), "BOOKING_CONFLICT");
    }

    @Test
    void rechecksAvailabilityAndSkillOnlyBeforeCommitment() throws Exception {
        invite(requestId);
        String block = """
                {"startAt":"2030-06-04T08:00:00+05:30","endAt":"2030-06-04T10:00:00+05:30"}
                """;
        send(TIME_OFF, worker, block, 201);
        conflict(assignment + "/respond", worker, ACCEPT, "WORKER_UNAVAILABLE");
        jdbc.update("DELETE FROM worker_time_off WHERE worker_id=?", Long.parseLong(workerId));
        jdbc.update("UPDATE skills SET is_active=false WHERE name='Plumbing'");
        try {
            conflict(assignment + "/respond", worker, ACCEPT, "WORKER_INELIGIBLE");
        } finally {
            jdbc.update("UPDATE skills SET is_active=true WHERE name='Plumbing'");
        }
        accept();
        var failure = read(put(SCHEDULES).contentType(MediaType.APPLICATION_JSON).content("{\"slots\":[]}"), worker, 400);
        assertThat(failure.at("/error/details/0/field").asText()).isEqualTo("slots");
        assertThat(failure.at("/error/details/0/code").asText()).isEqualTo("INVALID_VALUE");
        conflict(TIME_OFF, worker, block, "TIME_OFF_CONFLICT");
        send(TIME_OFF, worker, block.replace("08:00:00", "01:00:00").replace("10:00:00", "08:00:00"), 201);
        jdbc.update("UPDATE skills SET is_active=false WHERE name='Plumbing'");
        try {
            decide(propose(QUOTE, 0), APPROVE);
            send(assignment + "/start", worker, "{}", 200);
            var report = send(assignment + "/complete", worker, "{}", 200);
            send(assignment + "/completion/respond", customer, confirm(latestReport(report)), 200);
        } finally {
            jdbc.update("UPDATE skills SET is_active=true WHERE name='Plumbing'");
        }
        read(put(SCHEDULES).contentType(MediaType.APPLICATION_JSON).content("{\"slots\":[]}"), worker, 200);
    }

    @Test
    void mapsDeferredCommitFailuresAndRollsBackWithoutMaskingUnrelatedErrors() throws Exception {
        // Inject a deferred failure after the service's explicit checks, only in this disposable schema.
        jdbc.execute("""
                CREATE FUNCTION fail_at_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    RAISE EXCEPTION 'test failure' USING ERRCODE='23514', CONSTRAINT=TG_ARGV[0];
                END;
                $$
                """);
        try {
            jdbc.execute("""
                    CREATE CONSTRAINT TRIGGER test_coverage AFTER DELETE ON worker_schedules
                    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
                    EXECUTE FUNCTION fail_at_commit('worker_schedules_booking_coverage')
                    """);
            var error = read(put(SCHEDULES).contentType(MediaType.APPLICATION_JSON).content("{\"slots\":[]}"), worker, 400);
            assertThat(error.at("/error/details/0/field").asText()).isEqualTo("slots");
            assertThat(read(get(SCHEDULES), worker, 200).path("slots")).hasSize(3);
            jdbc.execute("DROP TRIGGER test_coverage ON worker_schedules");
            jdbc.execute("""
                    CREATE CONSTRAINT TRIGGER test_time_off AFTER INSERT ON worker_time_off
                    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
                    EXECUTE FUNCTION fail_at_commit('worker_time_off_validate_conflicts')
                    """);
            conflict(TIME_OFF, worker, """
                    {"startAt":"2030-06-04T08:00:00+05:30","endAt":"2030-06-04T10:00:00+05:30"}
                    """, "TIME_OFF_CONFLICT");
            assertThat(read(get(TIME_OFF), worker, 200).path("items")).isEmpty();
            jdbc.execute("""
                    CREATE CONSTRAINT TRIGGER test_other AFTER DELETE ON worker_schedules
                    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
                    EXECUTE FUNCTION fail_at_commit('unrelated_constraint')
                    """);
            error = read(put(SCHEDULES).contentType(MediaType.APPLICATION_JSON).content("{\"slots\":[]}"), worker, 500);
            assertThat(error.at("/error/code").asText()).isEqualTo("INTERNAL_ERROR");
        } finally {
            jdbc.execute("DROP FUNCTION fail_at_commit() CASCADE");
        }
    }
}
