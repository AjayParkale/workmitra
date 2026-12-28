package com.workmitra.worker.service;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.repository.AccountRepository.Status;
import com.workmitra.worker.dto.WorkerRequests;
import com.workmitra.worker.dto.WorkerRequests.CatalogQuery;
import com.workmitra.worker.dto.WorkerRequests.DiscoveryQuery;
import com.workmitra.worker.dto.WorkerRequests.ProfileUpdate;
import com.workmitra.worker.dto.WorkerResponses.OwnerProfile;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.dto.WorkerResponses.PublicWorker;
import com.workmitra.worker.dto.WorkerResponses.Skill;
import com.workmitra.worker.repository.CatalogRepository;
import com.workmitra.worker.repository.CatalogRepository.LockedCategory;
import com.workmitra.worker.repository.WorkerRepository;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerService {
    private final CatalogRepository catalog;
    private final WorkerRepository workers;
    private final AccountRepository accounts;

    public WorkerService(CatalogRepository catalog, WorkerRepository workers, AccountRepository accounts) {
        this.catalog = catalog;
        this.workers = workers;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Skill> catalog(CatalogQuery query) {
        return catalog.catalog(query);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<PublicWorker> discover(DiscoveryQuery query) {
        return workers.discover(query);
    }

    public PublicWorker detail(long workerId) {
        return workers.detail(workerId).orElseThrow(() -> new ApiException(Error.WORKER_NOT_FOUND));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OwnerProfile ownProfile(long userId) {
        requireWorker(accounts.findIdentity(userId).orElseThrow(() -> new ApiException(Error.UNAUTHORIZED)));
        return loadOwner(userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OwnerProfile updateProfile(long userId, ProfileUpdate update) {
        long workerId = lockOwnerId(userId);
        requireActiveSkills(update.skillIds());

        workers.updateProfile(workerId, update);
        return loadOwner(userId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long ownerId(long userId) {
        requireWorker(accounts.findIdentity(userId).orElseThrow(() -> new ApiException(Error.UNAUTHORIZED)));
        return workers.profileId(userId).orElseThrow(() -> new ApiException(Error.WORKER_NOT_FOUND));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long lockOwnerId(long userId) {
        requireWorker(accounts.lockIdentity(userId).orElseThrow(() -> new ApiException(Error.UNAUTHORIZED)));
        return workers.lockProfile(userId).orElseThrow(() -> new ApiException(Error.WORKER_NOT_FOUND));
    }

    private OwnerProfile loadOwner(long userId) {
        return workers.ownProfile(userId).orElseThrow(() -> new ApiException(Error.WORKER_NOT_FOUND));
    }

    private void requireActiveSkills(Set<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        var activeCategories = catalog.lockCategories(ids).stream().filter(LockedCategory::active)
                .map(LockedCategory::id).collect(Collectors.toSet());
        var skills = catalog.lockSkills(ids);
        if (skills.size() != ids.size() || skills.stream().anyMatch(skill ->
                !skill.active() || !activeCategories.contains(skill.categoryId()))) {
            throw WorkerRequests.issue("skillIds", "INVALID_VALUE");
        }
    }

    private static void requireWorker(Identity identity) {
        if (identity.status() != Status.ACTIVE) {
            throw new ApiException(Error.ACCOUNT_INACTIVE);
        }
        if (identity.role() != Role.WORKER) {
            throw new ApiException(Error.FORBIDDEN);
        }
    }
}
