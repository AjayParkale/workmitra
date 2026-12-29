package com.workmitra.auth.exception;

import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.exception.ApiException.ErrorResponse;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.BatchUpdateException;
import java.util.List;
import org.postgresql.util.PSQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> handle(ApiException failure) {
        var response = ResponseEntity.status(failure.error().status());
        if (failure.error() == Error.UNAUTHORIZED) {
            response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return response.body(failure.response());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<ErrorResponse> invalidJson() {
        return handle(ApiException.validation(List.of(new FieldIssue(null, "INVALID_JSON"))));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> forbidden() {
        return handle(new ApiException(Error.FORBIDDEN));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<ErrorResponse> unexpected(RuntimeException failure, HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        ApiException mapped = constraintFailure(failure, path);
        if (mapped != null) {
            return handle(mapped);
        }
        LOG.error("Unexpected API failure ({})", failure.getClass().getSimpleName());
        return handle(new ApiException(Error.INTERNAL_ERROR));
    }

    static ApiException constraintFailure(Throwable failure, String path) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof TransactionSystemException transaction && transaction.getApplicationException() != null) {
                return null;
            }
            if (cause instanceof BatchUpdateException batch && batch.getNextException() != null
                    && batch.getNextException() != batch.getCause()) {
                ApiException mapped = constraintFailure(batch.getNextException(), path);
                if (mapped != null) return mapped;
            }
            if (cause instanceof PSQLException sql && sql.getServerErrorMessage() != null) {
                String constraint = sql.getServerErrorMessage().getConstraint();
                if (constraint == null) return null;
                String key = sql.getSQLState() + ":" + constraint;
                if (path.equals("/api/v1/workers/me/schedules")) {
                    return switch (key) {
                        case "23514:worker_schedules_booking_coverage", "23P01:worker_schedules_active_window_excl" ->
                            ApiException.validation(List.of(new FieldIssue("slots", "INVALID_VALUE")));
                        default -> null;
                    };
                }
                if (path.equals("/api/v1/workers/me/time-off")) {
                    return switch (key) {
                        case "23514:worker_time_off_validate_conflicts", "23505:worker_time_off_worker_period_key" ->
                            new ApiException(Error.TIME_OFF_CONFLICT);
                        default -> null;
                    };
                }
                if (path.equals("/api/v1/bookings") || path.startsWith("/api/v1/bookings/")
                        || path.startsWith("/api/v1/quotations/")) {
                    return switch (key) {
                        case "23514:worker_schedules_booking_coverage", "23514:worker_time_off_validate_conflicts" ->
                            new ApiException(Error.WORKER_UNAVAILABLE);
                        case "23P01:booking_workers_active_reservation_excl" -> new ApiException(Error.BOOKING_CONFLICT);
                        case "23505:ux_bookings_one_active_attempt_per_request" -> new ApiException(Error.ACTIVE_BOOKING_EXISTS);
                        case "23505:ux_quotations_one_approved_per_assignment", "23505:ux_quotations_one_replacement" ->
                            new ApiException(Error.QUOTATION_CONFLICT);
                        default -> null;
                    };
                }
            }
        }
        return null;
    }
}
