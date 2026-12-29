package com.workmitra.booking.service;

import static com.workmitra.worker.dto.WorkerRequests.issue;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.booking.dto.BookingDtos.*;
import com.workmitra.booking.dto.BookingRequests.*;
import com.workmitra.booking.repository.BookingQueries;
import com.workmitra.booking.repository.BookingRepository;
import com.workmitra.booking.repository.BookingRepository.Keys;
import com.workmitra.booking.repository.BookingRepository.State;
import com.workmitra.worker.dto.WorkerRequests.Paging;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.repository.WorkerRepository;
import java.time.OffsetDateTime;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class BookingService {
    private final BookingRepository repository;
    private final BookingQueries queries;
    private final WorkerRepository workers;
    private final QuotationWorkflow quotations;

    public BookingService(BookingRepository repository, BookingQueries queries, WorkerRepository workers,
            QuotationWorkflow quotations) {
        this.repository = repository;
        this.queries = queries;
        this.workers = workers;
        this.quotations = quotations;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Summary> mine(Identity actor, Paging paging) {
        return queries.mine(actor, paging);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(Identity actor, long booking) {
        return queries.detail(actor, booking);
    }

    public ServiceRequest request(Identity actor, Requirements requirements) {
        repository.lockActor(actor);
        String category = repository.lockSkill(requirements.skillId());
        if (category == null) throw issue("skillId", "INVALID_VALUE");
        if (!category.equals(requirements.workType().equals("HOME_SERVICE") ? "home-services" : "agriculture")) {
            throw issue("workType", "INVALID_VALUE");
        }
        var now = repository.now();
        if (!requirements.startAt().isAfter(now)) throw issue("startAt", "INVALID_VALUE");
        return queries.request(repository.createRequest(actor, requirements, now));
    }

    public Detail invite(Identity actor, Invitation invitation) {
        Keys keys = repository.lockInvitation(actor, invitation);
        if (repository.activeAttempt(keys.request())) throw new ApiException(Error.ACTIVE_BOOKING_EXISTS);
        var now = repository.now();
        checkAvailability(keys, now, "OPEN");
        return queries.detail(actor, repository.invite(keys, now));
    }

    private void checkAvailability(Keys keys, OffsetDateTime now, String requestStatus) {
        if (!repository.bookable(keys, now, requestStatus)) throw new ApiException(Error.REQUEST_NOT_BOOKABLE);
        if (requestStatus.equals("OPEN") && workers.detail(keys.worker()).isEmpty()) {
            throw new ApiException(Error.WORKER_NOT_FOUND);
        }
        if (!repository.eligible(keys)) throw new ApiException(Error.WORKER_INELIGIBLE);
        if (repository.reservationConflict(keys)) throw new ApiException(Error.BOOKING_CONFLICT);
    }

    public Detail respond(Identity actor, long booking, long assignment, Decision decision) {
        State state = repository.lockBooking(actor, booking, assignment, decision.accepted());
        require(state, "REQUESTED");
        if (decision.accepted()) {
            checkAvailability(state.keys(), state.now(), "BOOKING_IN_PROGRESS");
            repository.accept(state);
            finish(actor, state, "ACCEPTED", "CONFIRMED", "RESPONDED", "ASSIGNMENT_CONFIRMED", null, null);
        } else {
            repository.cancel(state, actor, decision.reason(), true);
            finish(actor, state, "REJECTED", "CANCELLED", "RESPONDED", "REJECTED", decision.reason(), decision.reason());
        }
        return queries.detail(actor, booking);
    }

    public Detail cancel(Identity actor, long booking, String reason) {
        State state = repository.lockBooking(actor, booking, null, false);
        if (state.booking().equals("REQUESTED") && actor.role() == Role.WORKER) throw new ApiException(Error.FORBIDDEN);
        require(state, "REQUESTED", "ACCEPTED", "IN_PROGRESS");
        quotations.withdraw(actor, state);
        repository.cancel(state, actor, reason, false);
        finish(actor, state, "CANCELLED", "CANCELLED", "CANCELLED", "CANCELLED", reason, reason);
        return queries.detail(actor, booking);
    }

    public Detail propose(Identity actor, long booking, long assignment, Quote quote) {
        State state = repository.lockBooking(actor, booking, assignment, false);
        require(state, "ACCEPTED", "IN_PROGRESS");
        quotations.propose(actor, state, quote);
        return queries.detail(actor, booking);
    }

    public Detail decideQuote(Identity actor, long quotation, boolean approve) {
        long booking = repository.quotationBooking(actor, quotation);
        State state = repository.lockBooking(actor, booking, null, false);
        require(state, "ACCEPTED", "IN_PROGRESS");
        quotations.decide(actor, state, quotation, approve);
        return queries.detail(actor, booking);
    }

    public Detail start(Identity actor, long booking, long assignment) {
        State state = repository.lockBooking(actor, booking, assignment, false);
        require(state, "ACCEPTED");
        quotations.requireApproval(state, false);
        repository.transition(state, "IN_PROGRESS");
        finish(actor, state, "IN_PROGRESS", "IN_PROGRESS", "STARTED", "STARTED", null, null);
        return queries.detail(actor, booking);
    }

    public Detail complete(Identity actor, long booking, long assignment, String notes) {
        State state = repository.lockBooking(actor, booking, assignment, false);
        require(state, "IN_PROGRESS");
        quotations.requireApproval(state, true);
        repository.transition(state, "COMPLETION_PENDING");
        repository.report(state, notes);
        finish(actor, state, "COMPLETION_PENDING", "COMPLETION_PENDING", "COMPLETION_REPORTED",
                "COMPLETION_REPORTED", notes, null);
        return queries.detail(actor, booking);
    }

    public Detail resolve(Identity actor, long booking, long assignment, CompletionDecision decision) {
        State state = repository.lockBooking(actor, booking, assignment, false);
        require(state, "COMPLETION_PENDING");
        var reports = repository.reports(state);
        if (!reports.contains(decision.reportEventId())) throw new ApiException(Error.REPORT_NOT_FOUND);
        if (reports.getLast() != decision.reportEventId()) throw new ApiException(Error.STALE_REPORT);
        repository.resolve(state, decision.confirmed());
        String next = decision.confirmed() ? "COMPLETED" : "IN_PROGRESS";
        String event = decision.confirmed() ? "COMPLETION_CONFIRMED" : "REJECTED";
        repository.transition(state, next);
        if (decision.confirmed()) repository.requestStatus(state.keys().request(), "FULFILLED", state.now());
        finish(actor, state, next, next, event, event, decision.reason(), null);
        return queries.detail(actor, booking);
    }

    private static void require(State state, String... allowed) {
        String assignment = switch (state.booking()) {
            case "REQUESTED" -> "INVITED";
            case "ACCEPTED" -> "CONFIRMED";
            default -> state.booking();
        };
        String response = state.booking().equals("REQUESTED") ? "PENDING" : "ACCEPTED";
        if (!Set.of(allowed).contains(state.booking()) || !assignment.equals(state.assignment())
                || !response.equals(state.response())) throw new ApiException(Error.INVALID_BOOKING_STATE);
    }

    private void finish(Identity actor, State state, String booking, String assignment, String assignmentEvent,
            String bookingEvent, String note, String aggregateNote) {
        Keys keys = state.keys();
        repository.bookingStatus(state, booking);
        repository.event(keys.booking(), keys.assignment(), actor.id(), assignmentEvent, state.assignment(),
                assignment, note, state.now());
        repository.event(keys.booking(), null, actor.id(), bookingEvent, state.booking(), booking,
                aggregateNote, state.now());
    }
}
