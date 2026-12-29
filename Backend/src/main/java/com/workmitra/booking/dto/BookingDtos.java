package com.workmitra.booking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;

public final class BookingDtos {
    private BookingDtos() {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ServiceRequest(String serviceRequestId, String status, String requirementsConfirmedAt,
            String description, String skillId, String workType, int workersRequired, String startAt, String endAt,
            String dailyStartTime, String dailyEndTime, BigDecimal budgetAmount, String currencyCode,
            String address, BigDecimal latitude, BigDecimal longitude) {}

    public record Summary(String bookingId, String serviceRequestId, String status, String createdAt, String skillId,
            String startAt, String endAt, String assignmentId, String workerId, String responseStatus,
            String assignmentStatus) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Job(String serviceRequestId, String skillId, String workType, int workersRequired,
            String description, String startAt, String endAt, String dailyStartTime, String dailyEndTime,
            BigDecimal budgetAmount, String currencyCode, String address, BigDecimal latitude, BigDecimal longitude,
            String customerPhone) {}

    public record Period(String startAt, String endAt) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Quotation(String quotationId, BigDecimal amount, String currencyCode, String details, String status,
            String paymentStatus, String replacesQuotationId, String createdAt, String approvedAt) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Completion(String completionId, String workerReportedAt, String customerConfirmedAt,
            String confirmationStatus, String completionNotes) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Assignment(String assignmentId, String workerId, String workerName, String responseStatus,
            String assignmentStatus, String invitedAt, String respondedAt, String startedAt, Period reservedPeriod,
            String cancelledAt, String cancelledByRole, String cancellationReason, List<Quotation> quotations,
            Completion completion) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Event(String eventId, String assignmentId, String actorRole, String eventType, String previousStatus,
            String newStatus, String note, String occurredAt) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Detail(String bookingId, String status, String createdAt, String cancelledAt, Job serviceRequest,
            List<Assignment> assignments, List<Event> events) {}
}
