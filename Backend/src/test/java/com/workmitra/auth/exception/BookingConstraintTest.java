package com.workmitra.auth.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.workmitra.auth.exception.ApiException.Error;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.transaction.TransactionSystemException;

class BookingConstraintTest {
    private TransactionSystemException failure(String state, String constraint) {
        var sql = new PSQLException(new ServerErrorMessage("SERROR\0C" + state + "\0Mfailure\0n" + constraint + "\0"));
        return new TransactionSystemException("commit", new IllegalStateException(sql));
    }

    @Test
    void translatesWrappedCommitFailuresByConstraintAndRoute() {
        var coverage = failure("23514", "worker_schedules_booking_coverage");
        var timeOff = failure("23514", "worker_time_off_validate_conflicts");
        var slots = ApiExceptionHandler.constraintFailure(coverage, "/api/v1/workers/me/schedules");
        assertThat(slots.response().error().details()).containsExactly(new ApiException.FieldIssue("slots", "INVALID_VALUE"));
        assertThat(ApiExceptionHandler.constraintFailure(timeOff, "/api/v1/workers/me/time-off").error())
                .isEqualTo(Error.TIME_OFF_CONFLICT);
        assertThat(ApiExceptionHandler.constraintFailure(coverage, "/api/v1/bookings").error())
                .isEqualTo(Error.WORKER_UNAVAILABLE);
        assertThat(ApiExceptionHandler.constraintFailure(failure("23P01", "booking_workers_active_reservation_excl"),
                "/api/v1/bookings/1/assignments/1/respond").error()).isEqualTo(Error.BOOKING_CONFLICT);
    }

    @Test
    void leavesUnrelatedDatabaseErrorsUnmapped() {
        assertThat(ApiExceptionHandler.constraintFailure(failure("23P01", "other"), "/api/v1/bookings")).isNull();
        assertThat(ApiExceptionHandler.constraintFailure(failure("23505", "another_key"), "/api/v1/workers/me/time-off")).isNull();
        assertThat(ApiExceptionHandler.constraintFailure(failure("23514", "other"), "/api/v1/workers/me/schedules")).isNull();
    }
}
