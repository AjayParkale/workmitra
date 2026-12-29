package com.workmitra.booking.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class BookingRequestsTest {
    private final BookingRequests requests = new BookingRequests(new ObjectMapper());
    private static final String JOB = """
            {"description":"  Repair the kitchen pipe  ","skillId":"9","workersRequired":1,
            "workType":"HOME_SERVICE","address":"12 River Road","startAt":"2030-06-03T02:30:00Z",
            "endAt":"2030-06-04T00:00:00+05:30","dailyStartTime":"08:00","dailyEndTime":"24:00"}
            """;

    private byte[] bytes(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }

    private void invalid(String field, String code, Runnable action) {
        var failure = assertThrows(ApiException.class, action::run);
        assertThat(failure.response().error().details()).containsExactly(new FieldIssue(field, code));
    }

    @Test
    void midnightIs1440AndExcludesTheNextDate() {
        var job = requests.requirements(bytes(JOB));
        assertThat(job.dailyEnd()).isEqualTo(1440);
        assertThat(job.dailyStart()).isEqualTo(480);
        assertThat(job.description()).isEqualTo("Repair the kitchen pipe");
        assertThat(job.budget()).isNull();
        invalid("dailyStartTime","INVALID_VALUE", () -> requests.requirements(bytes(JOB.replace("08:00","24:00"))));
        invalid("dailyEndTime","INVALID_VALUE", () -> requests.requirements(bytes(JOB.replace("24:00","24:01"))));
    }

    @Test
    void validatesOffsetAndEveryIntersectingDate() {
        for (String end : List.of("2030-06-04T08:00:00+05:30", "2030-06-03T02:30:00Z",
                "2030-06-04T00:00:00", "2030-06-04T00:00:01Z", "2030-02-29T12:00:00Z")) {
            invalid("endAt","INVALID_VALUE", () -> requests.requirements(bytes(JOB.replace("2030-06-04T00:00:00+05:30", end))));
        }
        invalid("longitude","INVALID_VALUE", () -> requests.requirements(bytes(JOB.replace("{","{\"latitude\":1,"))));
        invalid("workersRequired","INVALID_TYPE", () -> requests.requirements(bytes(JOB.replace(":1,",":1.0,"))));
    }

    @Test
    void rejectsMalformedObjectsAndDuplicateKeysAtAnyDepth() {
        for (String body : List.of("[]", "{}", "{}{}", "{\"a\":{\"x\":1,\"x\":2}}", "{\"x\":1,\"x\":1}", "{")) {
            if (body.equals("{}")) {
                requests.start(bytes(body));
            } else {
                invalid(null,"INVALID_JSON", () -> requests.start(bytes(body)));
            }
        }
        invalid(null,"UNEXPECTED_FIELD", () -> requests.start(bytes("{\"startedAt\":null}")));
        invalid("workerId","INVALID_TYPE", () -> requests.invitation(bytes("{\"serviceRequestId\":\"3\",\"workerId\":4}")));
        invalid("workerId","INVALID_VALUE", () -> requests.invitation(bytes("{\"serviceRequestId\":\"3\",\"workerId\":\"04\"}")));
    }

    @Test
    void quoteRequiresExplicitPredecessorAndExactDecimals() {
        String quote = "{\"amount\":850.00,\"replacesQuotationId\":null,\"details\":\"  \"}";
        assertThat(requests.quotation(bytes(quote)).details()).isNull();
        for (String money : List.of("850.000","85e1","-1","10000000000")) {
            invalid("amount","INVALID_VALUE", () -> requests.quotation(bytes(quote.replace("850.00", money))));
        }
        invalid("replacesQuotationId","REQUIRED", () -> requests.quotation(bytes("{\"amount\":0}")));
        invalid(null,"UNEXPECTED_FIELD", () -> requests.quotation(bytes(quote.replace("{","{\"paymentStatus\":\"PAID\","))));
    }

    @Test
    void decisionsRequireOnlyApplicableReasonsAndReportIds() {
        invalid("reason","REQUIRED", () -> requests.respond(bytes("{\"decision\":\"REJECT\"}")));
        invalid(null,"UNEXPECTED_FIELD", () -> requests.respond(bytes("{\"decision\":\"ACCEPT\",\"reason\":null}")));
        invalid("reportEventId","REQUIRED", () -> requests.completion(bytes("{\"decision\":\"CONFIRM\"}")));
        invalid("reason","INVALID_VALUE", () -> requests.cancellation(bytes("{\"reason\":\"   \"}")));
        invalid("reason","INVALID_VALUE", () -> requests.cancellation(bytes("{\"reason\":\"" + "a".repeat(1001) + "\"}")));
        assertThat(requests.cancellation(bytes("{\"reason\":\"  Changed plans  \"}"))).isEqualTo("Changed plans");
        assertThat(requests.approve(bytes("{\"decision\":\"REJECT\"}"))).isFalse();
    }
}
