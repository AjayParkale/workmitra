package com.workmitra.booking.controller;

import static com.workmitra.worker.dto.WorkerRequests.positiveId;

import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.booking.dto.BookingDtos.*;
import com.workmitra.booking.dto.BookingRequests;
import com.workmitra.booking.service.BookingService;
import com.workmitra.worker.dto.WorkerRequests;
import com.workmitra.worker.dto.WorkerResponses.Page;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
class BookingController {
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String ASSIGNMENT = "/bookings/{bookingId}/assignments/{assignmentId}";
    private final BookingRequests requests;
    private final BookingService service;

    BookingController(BookingRequests requests, BookingService service) {
        this.requests = requests;
        this.service = service;
    }

    @PostMapping(path = "/service-requests", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    ServiceRequest request(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.request(actor, requests.requirements(body));
    }

    @PostMapping(path = "/bookings", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Detail invite(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.invite(actor, requests.invitation(body));
    }

    @GetMapping("/bookings/mine")
    Page<Summary> mine(@AuthenticationPrincipal Identity actor, HttpServletRequest request) {
        WorkerRequests.noBody(request);
        return service.mine(actor, WorkerRequests.pagination(request.getParameterMap()));
    }

    @GetMapping("/bookings/{bookingId}")
    Detail detail(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId) {
        WorkerRequests.noBody(request);
        WorkerRequests.noQuery(request.getParameterMap());
        return service.detail(actor, positiveId(bookingId, "bookingId"));
    }

    @PostMapping(path = ASSIGNMENT + "/respond", consumes = JSON)
    Detail respond(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId,
            @PathVariable String assignmentId, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.respond(actor, positiveId(bookingId, "bookingId"), positiveId(assignmentId, "assignmentId"),
                requests.respond(body));
    }

    @PostMapping(path = ASSIGNMENT + "/quotations", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Detail propose(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId,
            @PathVariable String assignmentId, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.propose(actor, positiveId(bookingId, "bookingId"), positiveId(assignmentId, "assignmentId"),
                requests.quotation(body));
    }

    @PostMapping(path = "/quotations/{quotationId}/respond", consumes = JSON)
    Detail decideQuote(@AuthenticationPrincipal Identity actor, HttpServletRequest request,
            @PathVariable String quotationId, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.decideQuote(actor, positiveId(quotationId, "quotationId"), requests.approve(body));
    }

    @PostMapping(path = ASSIGNMENT + "/start", consumes = JSON)
    Detail start(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId,
            @PathVariable String assignmentId, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        requests.start(body);
        return service.start(actor, positiveId(bookingId, "bookingId"), positiveId(assignmentId, "assignmentId"));
    }

    @PostMapping(path = ASSIGNMENT + "/complete", consumes = JSON)
    Detail complete(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId,
            @PathVariable String assignmentId, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.complete(actor, positiveId(bookingId, "bookingId"), positiveId(assignmentId, "assignmentId"),
                requests.notes(body));
    }

    @PostMapping(path = ASSIGNMENT + "/completion/respond", consumes = JSON)
    Detail resolve(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId,
            @PathVariable String assignmentId, @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.resolve(actor, positiveId(bookingId, "bookingId"), positiveId(assignmentId, "assignmentId"),
                requests.completion(body));
    }

    @PostMapping(path = "/bookings/{bookingId}/cancel", consumes = JSON)
    Detail cancel(@AuthenticationPrincipal Identity actor, HttpServletRequest request, @PathVariable String bookingId,
            @RequestBody byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return service.cancel(actor, positiveId(bookingId, "bookingId"), requests.cancellation(body));
    }
}
