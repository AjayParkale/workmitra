package com.workmitra.booking.service;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.booking.dto.BookingRequests.Quote;
import com.workmitra.booking.repository.BookingRepository;
import com.workmitra.booking.repository.BookingRepository.Price;
import com.workmitra.booking.repository.BookingRepository.State;
import com.workmitra.worker.dto.WorkerRequests;
import org.springframework.stereotype.Component;

@Component
class QuotationWorkflow {
    private final BookingRepository repository;

    QuotationWorkflow(BookingRepository repository) {
        this.repository = repository;
    }

    void propose(Identity actor, State state, Quote quote) {
        var prices = repository.prices(state);
        if (prices.isEmpty() != (quote.predecessor() == null)) {
            throw WorkerRequests.issue("replacesQuotationId", "INVALID_VALUE");
        }
        if (!prices.isEmpty()) {
            if (prices.stream().noneMatch(p -> p.id() == quote.predecessor())) {
                throw new ApiException(Error.QUOTATION_NOT_FOUND);
            }
            if (prices.getLast().status().equals("PROPOSED")) throw new ApiException(Error.QUOTATION_PENDING);
            if (prices.getLast().id() != quote.predecessor()) throw new ApiException(Error.QUOTATION_CONFLICT);
        } else if (!state.booking().equals("ACCEPTED")) {
            throw new ApiException(Error.INVALID_BOOKING_STATE);
        }
        event(actor, state, repository.quote(state, quote), "PROPOSED");
    }

    void decide(Identity actor, State state, long id, boolean approve) {
        var prices = repository.prices(state);
        Price selected = prices.stream().filter(p -> p.id() == id).findFirst()
                .orElseThrow(() -> new ApiException(Error.QUOTATION_NOT_FOUND));
        if (!selected.status().equals("PROPOSED")) throw new ApiException(Error.QUOTATION_CONFLICT);
        if (approve) {
            // The currently approved price may precede one or more rejected revisions.
            prices.stream().filter(p -> p.status().equals("APPROVED"))
                    .forEach(p -> change(actor, state, p.id(), "SUPERSEDED"));
        }
        change(actor, state, id, approve ? "APPROVED" : "REJECTED");
    }

    void withdraw(Identity actor, State state) {
        repository.prices(state).stream().filter(p -> p.status().equals("PROPOSED"))
                .forEach(p -> change(actor, state, p.id(), "WITHDRAWN"));
    }

    void requireApproval(State state, boolean reporting) {
        var prices = repository.prices(state);
        if (prices.stream().noneMatch(p -> p.status().equals("APPROVED"))) throw new ApiException(Error.QUOTATION_REQUIRED);
        if (reporting && prices.stream().anyMatch(p -> p.status().equals("PROPOSED"))) {
            throw new ApiException(Error.QUOTATION_PENDING);
        }
    }

    private void change(Identity actor, State state, long id, String status) {
        repository.changePrice(state, id, status);
        event(actor, state, id, status);
    }

    private void event(Identity actor, State state, long id, String status) {
        repository.event(state.keys().booking(), state.keys().assignment(), actor.id(), "QUOTE_CHANGED",
                state.assignment(), state.assignment(), "quotationId=" + id + ";status=" + status, state.now());
    }
}
