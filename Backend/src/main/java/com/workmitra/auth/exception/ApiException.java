package com.workmitra.auth.exception;

import java.util.List;
import org.springframework.http.HttpStatus;

public final class ApiException extends RuntimeException {
    public enum Error {
        VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Invalid request."),
        INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid email or password."),
        UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication required."),
        ACCOUNT_INACTIVE(HttpStatus.FORBIDDEN, "This account is inactive."),
        FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied."),
        WORKER_NOT_FOUND(HttpStatus.NOT_FOUND, "Worker profile not found."),
        TIME_OFF_NOT_FOUND(HttpStatus.NOT_FOUND, "Time off not found."),
        TIME_OFF_CONFLICT(HttpStatus.CONFLICT, "Time off overlaps an existing period."),
        ACCOUNT_CONFLICT(HttpStatus.CONFLICT, "An account already uses that email or phone number."),
        SERVICE_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "Service request not found."),
        BOOKING_NOT_FOUND(HttpStatus.NOT_FOUND, "Booking not found."),
        ASSIGNMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Assignment not found."),
        QUOTATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Quotation not found."),
        REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "Completion report not found."),
        ACTIVE_BOOKING_EXISTS(HttpStatus.CONFLICT, "Service request already has an active booking."),
        REQUEST_NOT_BOOKABLE(HttpStatus.CONFLICT, "Service request cannot be booked."),
        WORKER_INELIGIBLE(HttpStatus.CONFLICT, "Worker is no longer eligible for this job."),
        WORKER_UNAVAILABLE(HttpStatus.CONFLICT, "Worker is unavailable for the requested hours."),
        BOOKING_CONFLICT(HttpStatus.CONFLICT, "Worker has an overlapping reservation."),
        INVALID_BOOKING_STATE(HttpStatus.CONFLICT, "Action is invalid for the current booking state."),
        QUOTATION_REQUIRED(HttpStatus.CONFLICT, "An approved quotation is required."),
        QUOTATION_PENDING(HttpStatus.CONFLICT, "A quotation awaits a decision."),
        QUOTATION_CONFLICT(HttpStatus.CONFLICT, "Quotation is no longer current."),
        STALE_REPORT(HttpStatus.CONFLICT, "Completion report is no longer current."),
        INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");

        private final HttpStatus status;
        private final String message;

        Error(HttpStatus status, String message) {
            this.status = status;
            this.message = message;
        }

        public HttpStatus status() {
            return status;
        }

        public ErrorResponse response(List<FieldIssue> details) {
            return new ErrorResponse(new ErrorBody(name(), message, details));
        }
    }

    public record FieldIssue(String field, String code) {}
    public record ErrorBody(String code, String message, List<FieldIssue> details) {}
    public record ErrorResponse(ErrorBody error) {}

    private final Error error;
    private final List<FieldIssue> details;

    public ApiException(Error error) {
        this(error, List.of());
    }

    private ApiException(Error error, List<FieldIssue> details) {
        super(error.message);
        this.error = error;
        this.details = List.copyOf(details);
    }

    public static ApiException validation(List<FieldIssue> details) {
        return new ApiException(Error.VALIDATION_ERROR, details);
    }

    public Error error() {
        return error;
    }

    public ErrorResponse response() {
        return error.response(details);
    }
}
