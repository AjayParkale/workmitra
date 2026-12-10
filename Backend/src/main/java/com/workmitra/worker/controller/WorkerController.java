package com.workmitra.worker.controller;

import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.worker.dto.ProfileUpdateReader;
import com.workmitra.worker.dto.WorkerRequests;
import com.workmitra.worker.dto.WorkerResponses.OwnerProfile;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.dto.WorkerResponses.PublicWorker;
import com.workmitra.worker.dto.WorkerResponses.Skill;
import com.workmitra.worker.service.WorkerService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
class WorkerController {
    private final WorkerService workers;
    private final ProfileUpdateReader updates;

    WorkerController(WorkerService workers, ProfileUpdateReader updates) {
        this.workers = workers;
        this.updates = updates;
    }

    @GetMapping("/skills")
    Page<Skill> skills(HttpServletRequest request) {
        requireNoBody(request);
        return workers.catalog(WorkerRequests.catalog(request.getParameterMap()));
    }

    @GetMapping("/workers")
    Page<PublicWorker> discover(HttpServletRequest request) {
        requireNoBody(request);
        return workers.discover(WorkerRequests.discovery(request.getParameterMap()));
    }

    @GetMapping("/workers/me")
    OwnerProfile ownProfile(@AuthenticationPrincipal Identity identity, HttpServletRequest request) {
        requireNoBody(request);
        WorkerRequests.noQuery(request.getParameterMap());
        return workers.ownProfile(identity.id());
    }

    @PutMapping(path = "/workers/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    OwnerProfile updateProfile(@AuthenticationPrincipal Identity identity, HttpServletRequest request,
            @RequestBody(required = false) byte[] body) {
        WorkerRequests.noQuery(request.getParameterMap());
        return workers.updateProfile(identity.id(), updates.read(body));
    }

    @GetMapping("/workers/{workerId}")
    PublicWorker detail(@PathVariable String workerId, HttpServletRequest request) {
        requireNoBody(request);
        WorkerRequests.noQuery(request.getParameterMap());
        return workers.detail(WorkerRequests.positiveId(workerId, "workerId"));
    }

    private static void requireNoBody(HttpServletRequest request) {
        try {
            if (request.getInputStream().read() == -1) {
                return;
            }
        } catch (IOException failure) {
            throw WorkerRequests.issue(null, "INVALID_JSON");
        }
        throw WorkerRequests.issue(null, "INVALID_JSON");
    }
}
