package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.repository.AccountRepository;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.security.JwtTokens;
import java.sql.SQLException;
import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:auth-integration.properties")
class AvailabilityIntegrationTest {
    private static final String WORKERS = "/api/v1/workers";
    private static final String SCHEDULES = WORKERS + "/me/schedules";
    private static final String TIME_OFF = WORKERS + "/me/time-off";
    private static final String WEEK = """
            {"slots":[
              {"dayOfWeek":7,"startTime":"23:59","endTime":"24:00"},
              {"dayOfWeek":1,"startTime":"12:00","endTime":"16:00"},
              {"dayOfWeek":1,"startTime":"00:00","endTime":"12:00"}]}
            """;
    private static final String PERIOD = """
            {"startAt":"2030-06-03T03:30:00Z","endAt":"2030-06-03T12:00:00+05:30","reason":"  Private appointment  "}
            """;
    private static TestDatabase database;

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtTokens tokens;
    @Autowired private AccountRepository accounts;
    private String owner;
    private String other;
    private long workerId;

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
    void setUp() {
        jdbc.update("DELETE FROM worker_time_off");
        jdbc.update("DELETE FROM worker_schedules");
        jdbc.update("DELETE FROM worker_skills");
        jdbc.update("DELETE FROM worker_profiles");
        jdbc.update("DELETE FROM users");
        owner = createAccount(2, Role.WORKER);
        other = createAccount(3, Role.WORKER);
        workerId = jdbc.queryForObject("SELECT id FROM worker_profiles ORDER BY id LIMIT 1", Long.class);
        jdbc.update("INSERT INTO worker_skills (worker_id, skill_id) SELECT ?, id FROM skills WHERE name = 'Plumbing'",
                workerId);
    }

    private String createAccount(int number, Role role) {
        var account = accounts.createUser("Test Worker", "worker" + number + "@example.test",
                "+91987654321" + number, "x".repeat(60), role);
        if (role == Role.WORKER) {
            accounts.createWorkerProfile(account.id(), "Pune", "Central");
        }
        return "Bearer " + tokens.issue(account).accessToken();
    }

    private ResultActions request(MockHttpServletRequestBuilder request, String bearer) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    private ResultActions replace(String body) throws Exception {
        return request(put(SCHEDULES).contentType(MediaType.APPLICATION_JSON).content(body), owner);
    }

    private ResultActions create(String body) throws Exception {
        return request(post(TIME_OFF).contentType(MediaType.APPLICATION_JSON).content(body), owner);
    }

    private JsonNode response(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    @Test
    void protectsEveryRouteUsingCurrentAccountStatusAndRole() throws Exception {
        String customer = createAccount(4, Role.CUSTOMER);
        String admin = createAccount(5, Role.ADMIN);
        for (var route : List.of(get(SCHEDULES), put(SCHEDULES), get(TIME_OFF), post(TIME_OFF), delete(TIME_OFF + "/1"))) {
            mvc.perform(route).andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        }
        for (String bearer : List.of(customer, admin)) {
            request(get(SCHEDULES), bearer).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        }
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE email = 'worker2@example.test'");
        request(get(TIME_OFF), owner).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_INACTIVE"));
        jdbc.update("UPDATE users SET account_status = 'ACTIVE', role = 'CUSTOMER' WHERE email = 'worker2@example.test'");
        replace(WEEK).andExpect(status().isForbidden());
        jdbc.update("DELETE FROM worker_profiles WHERE id <> ?", workerId);
        request(get(SCHEDULES), other).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("WORKER_NOT_FOUND"));
        mvc.perform(options(TIME_OFF + "/1").header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("DELETE")));
    }

    @Test
    void preservesIdsAndAuditTimestampsWhenReplacingOverlappingOldSlots() throws Exception {
        request(get(SCHEDULES), owner).andExpect(status().isOk()).andExpect(jsonPath("$.slots").isEmpty());
        var week = response(replace(WEEK).andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[*].dayOfWeek").value(contains(1, 1, 7)))
                .andExpect(jsonPath("$.slots[*].startTime").value(contains("00:00", "12:00", "23:59")))
                .andExpect(jsonPath("$.slots[2].endTime").value("24:00"))
                .andExpect(jsonPath("$.slots[2].scheduleId").isString())
                .andExpect(jsonPath("$.slots[2].isActive").doesNotExist()));
        assertThat(response(request(get(SCHEDULES), owner))).isEqualTo(week);
        var saved = jdbc.queryForList("SELECT * FROM worker_schedules WHERE worker_id = ? ORDER BY id", workerId);
        assertThat(response(replace(WEEK))).isEqualTo(week);
        assertThat(jdbc.queryForList("SELECT * FROM worker_schedules WHERE worker_id = ? ORDER BY id", workerId))
                .isEqualTo(saved);
        var changed = response(replace(WEEK.replace("16:00", "18:00")).andExpect(status().isOk()));
        assertThat(changed.at("/slots/1/scheduleId")).isNotEqualTo(week.at("/slots/1/scheduleId"));
        assertThat(changed.at("/slots/2")).isEqualTo(week.at("/slots/2"));
        assertThat(jdbc.queryForList("SELECT * FROM worker_schedules WHERE worker_id = ? AND day_of_week = 7", workerId))
                .containsExactly(saved.getLast());
        request(get(SCHEDULES), other).andExpect(jsonPath("$.slots").isEmpty());
        replace("{\"slots\":[]}").andExpect(status().isOk()).andExpect(jsonPath("$.slots").isEmpty());
        request(get(SCHEDULES), owner).andExpect(jsonPath("$.slots").isEmpty());
        mvc.perform(get(WORKERS + "/" + workerId)).andExpect(status().isOk());
    }

    @Test
    void rollsBackDeletionsAndInsertsOnDatabaseFailure() throws Exception {
        replace(WEEK).andExpect(status().isOk());
        var before = jdbc.queryForList("SELECT * FROM worker_schedules ORDER BY id");
        jdbc.execute("ALTER TABLE worker_schedules ADD CONSTRAINT test_failure CHECK (day_of_week <> 6)");
        try {
            replace(WEEK.replace("16:00", "18:00").replace("dayOfWeek\":7", "dayOfWeek\":6"))
                    .andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForList("SELECT * FROM worker_schedules ORDER BY id")).isEqualTo(before);
        } finally {
            jdbc.execute("ALTER TABLE worker_schedules DROP CONSTRAINT test_failure");
        }
    }

    @Test
    void keepsAvailabilityPrivateAndDeletesOnlyOwnedTimeOff() throws Exception {
        replace(WEEK).andExpect(status().isOk());
        JsonNode period = response(create(PERIOD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.startAt").value("2030-06-03T09:00:00+05:30"))
                .andExpect(jsonPath("$.endAt").value("2030-06-03T12:00:00+05:30"))
                .andExpect(jsonPath("$.reason").value("Private appointment"))
                .andExpect(jsonPath("$.timeOffId").isString()));
        String path = TIME_OFF + "/" + period.get("timeOffId").asText();
        for (String publicPath : List.of(WORKERS, WORKERS + "/" + workerId)) {
            mvc.perform(get(publicPath).header(HttpHeaders.AUTHORIZATION, owner))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Private appointment"))))
                    .andExpect(content().string(not(containsString("scheduleId"))))
                    .andExpect(content().string(not(containsString("timeOffId"))));
        }
        request(get(TIME_OFF), other).andExpect(jsonPath("$.items").isEmpty());
        var foreign = response(request(delete(path), other).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("TIME_OFF_NOT_FOUND")));
        assertThat(response(request(get(TIME_OFF), owner)).at("/items/0")).isEqualTo(period);
        request(delete(path), owner).andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(response(request(delete(path), owner).andExpect(status().isNotFound()))).isEqualTo(foreign);
    }

    @Test
    void listsOngoingAndFuturePeriodsWithStablePaginationAndNumericIds() throws Exception {
        jdbc.update("""
                INSERT INTO worker_time_off (worker_id, start_at, end_at)
                VALUES (?, now() - interval '2 days', now() - interval '1 day'),
                       (?, now() - interval '1 hour', now() + interval '1 hour')
                """, workerId, workerId);
        // Equal start times exercise the numeric tie-breaker independently of the write API.
        jdbc.update("""
                INSERT INTO worker_time_off (id, worker_id, start_at, end_at) OVERRIDING SYSTEM VALUE
                VALUES (10000, ?, now() + interval '1 day', now() + interval '3 days'),
                       (9999, ?, now() + interval '1 day', now() + interval '2 days')
                """, workerId, workerId);
        request(get(TIME_OFF), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.pagination.pageSize").value(20))
                .andExpect(jsonPath("$.pagination.totalItems").value(3))
                .andExpect(jsonPath("$.items[1].timeOffId").value("9999"))
                .andExpect(jsonPath("$.items[2].timeOffId").value("10000"));
        request(get(TIME_OFF).param("pageSize", "2").param("page", "2"), owner)
                .andExpect(jsonPath("$.pagination.totalPages").value(2))
                .andExpect(jsonPath("$.items[*].timeOffId").value(contains("10000")));
        request(get(TIME_OFF).param("pageSize", "100").param("page", "2147483647"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.pagination.totalItems").value(3));
    }

    @Test
    void acceptsAdjacentTimeOffButRejectsDuplicatesAndPartialOverlaps() throws Exception {
        create(PERIOD).andExpect(status().isCreated());
        for (String period : List.of(PERIOD, PERIOD.replace("12:00:00", "13:00:00"),
                PERIOD.replace("03:30:00", "05:30:00"))) {
            create(period).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("TIME_OFF_CONFLICT"));
        }
        create("""
                {"startAt":"2030-06-03T08:30:00+02:00","endAt":"2030-06-03T09:00:00+02:00","reason":"  \\t  "}
                """).andExpect(status().isCreated())
                .andExpect(jsonPath("$.startAt").value("2030-06-03T12:00:00+05:30"))
                .andExpect(jsonPath("$.reason").hasJsonPath())
                .andExpect(jsonPath("$.reason").value(org.hamcrest.Matchers.nullValue()));
        create("""
                {"startAt":"2020-01-01T00:00:00Z","endAt":"2020-01-02T00:00:00Z"}
                """).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("endAt"));
    }

    @Test
    void rejectsMalformedSchedulesAndPeriodsWithoutChangingData() throws Exception {
        for (String body : List.of("{}", "{\"slots\":null}", "{\"slots\":{}}", "{\"slots\":[null]}",
                WEEK.replace("23:59", "24:00"), WEEK.replace("24:00", "00:00"),
                WEEK.replace("12:00", "12:60"), WEEK.replace("12:00", "1:00"),
                WEEK.replace("16:00", "16:00:00"), WEEK.replace("Week\":7", "Week\":0"),
                WEEK.replace("Week\":7", "Week\":8"), WEEK.replace("Week\":7", "Week\":7.0"),
                WEEK.replace("Week\":7", "Week\":\"7\""), WEEK.replace("Week\":7", "Week\":7,\"is_active\":true"),
                WEEK.replace("Week\":7", "Week\":7,\"scheduleId\":\"3\""),
                WEEK.replace("Week\":7", "Week\":7,\"isActive\":false"),
                WEEK.replace("00:00\",\"endTime\":\"12:00", "00:00\",\"endTime\":\"12:01"),
                WEEK.replace("23:59", "23:59 "), WEEK + "{}")) {
            replace(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        }
        for (String body : List.of(PERIOD.replace("03:30:00Z", "03:30:00"),
                PERIOD.replace("12:00:00+05:30", "09:00:00+05:30"),
                PERIOD.replace("12:00:00+05:30", "08:00:00+05:30"),
                PERIOD.replace("  Private appointment  ", "x".repeat(501)),
                PERIOD.replace("\"reason\":", "\"workerId\":"),
                PERIOD.replace("\"reason\":", "\"reason\":null,\"reason\":"),
                PERIOD.replace("\"  Private appointment  \"", "123"),
                PERIOD.replace("  Private appointment  ", "\\u0000"))) {
            create(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        }
        for (String id : List.of("0", "-1", "01", "abc", "9223372036854775808")) {
            request(delete(TIME_OFF + "/" + id), owner).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.details[0].field").value("timeOffId"));
        }
        request(get(TIME_OFF).param("pageSize", "101"), owner).andExpect(status().isBadRequest());
        request(get(TIME_OFF).param("page", "01"), owner).andExpect(status().isBadRequest());
        request(get(TIME_OFF).param("page", "1", "1"), owner).andExpect(status().isBadRequest());
        request(get(TIME_OFF).param("workerId", "1"), owner).andExpect(status().isBadRequest());
        request(get(SCHEDULES).content("{}"), owner).andExpect(status().isBadRequest());
        request(delete(TIME_OFF + "/1").content("{}"), owner).andExpect(status().isBadRequest());
        request(get(SCHEDULES), owner).andExpect(jsonPath("$.slots").isEmpty());
        request(get(TIME_OFF), owner).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void serializesConcurrentFullWeekReplacements() throws Exception {
        String second = WEEK.replace("16:00", "18:00").replace("dayOfWeek\":7", "dayOfWeek\":6");
        var results = concurrently(put(SCHEDULES).content(WEEK), put(SCHEDULES).content(second));
        assertThat(results).allSatisfy(result -> result.andExpect(status().isOk()));
        JsonNode saved = response(request(get(SCHEDULES), owner));
        assertThat(saved).isIn(response(results.getFirst()), response(results.getLast()));
        assertThat(saved.get("slots").size()).isEqualTo(3);
    }

    @Test
    void concurrentOverlappingTimeOffCreatesOnlyOnePeriod() throws Exception {
        var results = concurrently(post(TIME_OFF).content(PERIOD),
                post(TIME_OFF).content(PERIOD.replace("12:00:00", "13:00:00")));
        assertThat(results).extracting(result -> result.andReturn().getResponse().getStatus())
                .containsExactlyInAnyOrder(201, 409);
        for (var result : results) {
            if (result.andReturn().getResponse().getStatus() == 409) {
                result.andExpect(jsonPath("$.error.code").value("TIME_OFF_CONFLICT"));
            }
        }
        request(get(TIME_OFF), owner).andExpect(jsonPath("$.pagination.totalItems").value(1));
    }

    private List<ResultActions> concurrently(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second)
            throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = List.of(first, second).stream().map(builder -> executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return request(builder.contentType(MediaType.APPLICATION_JSON), owner);
            })).toList();
            return List.of(futures.getFirst().get(10, TimeUnit.SECONDS), futures.getLast().get(10, TimeUnit.SECONDS));
        }
    }
}
