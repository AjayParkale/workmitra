package com.workmitra.availability.controller;

import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.availability.dto.AvailabilityDtos.Schedule;
import com.workmitra.availability.dto.AvailabilityDtos.TimeOff;
import com.workmitra.availability.dto.AvailabilityRequests;
import com.workmitra.availability.service.AvailabilityService;
import com.workmitra.worker.dto.WorkerRequests;
import com.workmitra.worker.dto.WorkerResponses.Page;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/workers/me", produces = MediaType.APPLICATION_JSON_VALUE)
class AvailabilityController {
    private final AvailabilityService availability;
    private final AvailabilityRequests requests;

    AvailabilityController(AvailabilityService availability, AvailabilityRequests requests) {
        this.availability = availability;
        this.requests = requests;
    }

    @GetMapping("/schedules")
    Schedule schedules(@AuthenticationPrincipal Identity identity, HttpServletRequest request) {
        requireNoBody(request);
        WorkerRequests.noQuery(request.getParameterMap());
        return availability.schedules(identity.id());
    }

    @PutMapping(path = "/schedules", consumes = MediaType.APPLICATION_JSON_VALUE)
    Schedule replace(@AuthenticationPrincipal Identity identity, HttpServletRequest request,
            @RequestBody(required = false) byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return availability.replace(identity.id(), requests.schedule(body));
    }

    @GetMapping("/time-off")
    Page<TimeOff> timeOff(@AuthenticationPrincipal Identity identity, HttpServletRequest request) {
        requireNoBody(request);
        return availability.timeOff(identity.id(), WorkerRequests.pagination(request.getParameterMap()));
    }

    @PostMapping(path = "/time-off", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    TimeOff createTimeOff(@AuthenticationPrincipal Identity identity, HttpServletRequest request,
            @RequestBody(required = false) byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return availability.createTimeOff(identity.id(), requests.timeOff(body));
    }

    @DeleteMapping("/time-off/{timeOffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTimeOff(@AuthenticationPrincipal Identity identity, HttpServletRequest request,
            @PathVariable String timeOffId) {
        requireNoBody(request);
        WorkerRequests.noQuery(request.getParameterMap());
        availability.deleteTimeOff(identity.id(), WorkerRequests.positiveId(timeOffId, "timeOffId"));
    }

    private static void requireNoBody(HttpServletRequest request) {
        try {
            if (request.getInputStream().read() == -1) {
                return;
            }
        } catch (IOException failure) {
            throw WorkerRequests.issue(null, "INVALID_JSON");
        }
        throw WorkerRequests.issue(null, "UNEXPECTED_FIELD");
    }
}
