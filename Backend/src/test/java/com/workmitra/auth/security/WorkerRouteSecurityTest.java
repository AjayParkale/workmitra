package com.workmitra.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workmitra.auth.repository.AccountRepository;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.repository.AccountRepository.Status;
import com.workmitra.auth.service.AccountService;
import com.workmitra.availability.dto.AvailabilityRequests;
import com.workmitra.availability.service.AvailabilityService;
import com.workmitra.booking.dto.BookingRequests;
import com.workmitra.booking.service.BookingService;
import com.workmitra.worker.dto.ProfileUpdateReader;
import com.workmitra.worker.dto.WorkerRequests.CatalogQuery;
import com.workmitra.worker.dto.WorkerRequests.DiscoveryQuery;
import com.workmitra.worker.dto.WorkerRequests.ProfileUpdate;
import com.workmitra.worker.dto.WorkerResponses.OwnerProfile;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.dto.WorkerResponses.Pagination;
import com.workmitra.worker.dto.WorkerResponses.PublicWorker;
import com.workmitra.worker.dto.WorkerResponses.Skill;
import com.workmitra.worker.service.WorkerService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.BeanOverrideTestExecutionListener;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest
@Import({SecurityConfig.class, JwtTokens.class, ProfileUpdateReader.class, AvailabilityRequests.class, BookingRequests.class})
@TestPropertySource(locations = "classpath:auth-integration.properties")
// The MVC slice uses bean stubs and can run without Mockito attaching a Java agent.
@TestExecutionListeners({ServletTestExecutionListener.class, BeanOverrideTestExecutionListener.class,
        DependencyInjectionTestExecutionListener.class})
class WorkerRouteSecurityTest {
    private static final String WORKERS = "/api/v1/workers";
    private static final String ME = WORKERS + "/me";

    private static final Identity OWNER = new Identity(23, Role.WORKER, Status.ACTIVE);

    @TestBean private AccountService accounts;
    @TestBean private WorkerService workers;
    @TestBean private AvailabilityService availability;
    @TestBean private BookingService bookings;
    @Autowired private MockMvc mvc;
    @Autowired private JwtTokens tokens;

    @Test
    void bypassesBearerAuthenticationForPublicReadsAndProtectsTheLiteralOwnerRoute() throws Exception {
        for (String path : List.of("/api/v1/skills", WORKERS, WORKERS + "/8")) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer invalid")).andExpect(status().isOk());
        }
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void resolvesOwnerByJwtSubjectAndRunsStrictPutValidation() throws Exception {
        String bearer = "Bearer " + tokens.issue(OWNER).accessToken();
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.userId").value("23"))
                .andExpect(jsonPath("$.workerId").value("8"));
        mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"city\":\"Pune\",\"city\":\"Mumbai\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.error.details[0].code").value("INVALID_JSON"));
        mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bio":null,"experienceYears":0,"rateAmount":null,"rateUnit":null,
                                 "city":" Pune ","area":"Central","latitude":null,"longitude":null,
                                 "serviceRadiusKm":10.00,"skillIds":[]}
                                """))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.inactiveSkillIds").isEmpty());
    }

    @Test
    void protectsNestedRoutesAndAllowsDeletePreflight() throws Exception {
        String schedules = ME + "/schedules";
        String timeOff = ME + "/time-off";
        for (var request : List.of(get(schedules), put(schedules), get(timeOff), post(timeOff), delete(timeOff + "/1"))) {
            mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        }
        mvc.perform(options(timeOff + "/1").header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        org.hamcrest.Matchers.containsString("DELETE")));
    }

    @Test
    void rejectsAvailabilityHygieneViolationsBeforePersistence() throws Exception {
        String schedules = ME + "/schedules";
        String timeOff = ME + "/time-off";
        String bearer = "Bearer " + tokens.issue(OWNER).accessToken();
        for (var request : List.of(get(schedules).content("x"), get(timeOff).content("x"),
                delete(timeOff + "/1").content("x"), get(schedules).param("page", "1"),
                put(schedules).param("workerId", "8").contentType(MediaType.APPLICATION_JSON).content("{}"),
                post(timeOff).param("page", "1").contentType(MediaType.APPLICATION_JSON).content("{}"),
                delete(timeOff + "/1").param("workerId", "8"), get(timeOff).param("categoryId", "1"))) {
            mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(jsonPath("$.error.details[0].code").value("UNEXPECTED_FIELD"));
        }
        mvc.perform(get(timeOff).param("page", "1", "1").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("page"))
                .andExpect(jsonPath("$.error.details[0].code").value("INVALID_VALUE"));
        mvc.perform(put(schedules).header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"slots":[{"dayOfWeek":1,"dayOfWeek":2,"startTime":"08:00","endTime":"09:00"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].code").value("INVALID_JSON"));
    }

    @Test
    void protectsBookingRoutesAndRejectsInvalidRequestsWithoutDatabaseAccess() throws Exception {
        String booking = "/api/v1/bookings/1";
        String assignment = booking + "/assignments/2";
        for (var route : List.of(post("/api/v1/service-requests"), post("/api/v1/bookings"),
                get("/api/v1/bookings/mine"), get(booking), post(assignment + "/respond"),
                post(assignment + "/quotations"), post("/api/v1/quotations/3/respond"),
                post(assignment + "/start"), post(assignment + "/complete"),
                post(assignment + "/completion/respond"), post(booking + "/cancel"))) {
            mvc.perform(route.header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        }
        String bearer = "Bearer " + tokens.issue(OWNER).accessToken();
        for (var route : List.of(post("/api/v1/service-requests"), post("/api/v1/bookings"),
                post("/api/v1/quotations/3/respond"), post(assignment + "/completion/respond"))) {
            mvc.perform(route.header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(status().isForbidden())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        }
        for (var route : List.of(get(booking).content("x"), get(booking).param("page", "1"),
                get("/api/v1/bookings/mine").param("page", "1", "2"),
                post(assignment + "/start").contentType(MediaType.APPLICATION_JSON).content("{\"x\":1}"))) {
            mvc.perform(route.header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isBadRequest())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        }
    }

    static BookingService bookings() {
        return new BookingService(null, null, null, null);
    }

    static AvailabilityService availability() {
        return new AvailabilityService(null, null);
    }

    static AccountService accounts() {
        var repository = new AccountRepository(null) {
            @Override
            public Optional<Identity> findIdentity(long userId) {
                assertThat(userId).isEqualTo(OWNER.id());
                return Optional.of(OWNER);
            }
        };
        return new AccountService(repository, new BCryptPasswordEncoder(4));
    }

    static WorkerService workers() {
        return new WorkerService(null, null, null) {
            @Override
            public Page<Skill> catalog(CatalogQuery query) {
                return new Page<>(List.of(), new Pagination(1, 20, 0, 0));
            }

            @Override
            public Page<PublicWorker> discover(DiscoveryQuery query) {
                return new Page<>(List.of(), new Pagination(1, 20, 0, 0));
            }

            @Override
            public PublicWorker detail(long workerId) {
                assertThat(workerId).isEqualTo(8);
                return new PublicWorker("8", "Test Worker", null, 0, null, null, "INR",
                        "Pune", "Central", "PENDING", List.of(), null);
            }

            @Override
            public OwnerProfile updateProfile(long userId, ProfileUpdate update) {
                assertThat(update.city()).isEqualTo("Pune");
                assertThat(update.serviceRadiusKm()).isEqualTo(new BigDecimal("10.00"));
                return ownProfile(userId);
            }

            @Override
            public OwnerProfile ownProfile(long userId) {
                assertThat(userId).isEqualTo(OWNER.id());
                return new OwnerProfile("8", "23", "Test Worker", null, 0, null, null, "INR",
                        "Pune", "Central", null, null, BigDecimal.TEN, "PENDING", List.of(), List.of());
            }
        };
    }
}
