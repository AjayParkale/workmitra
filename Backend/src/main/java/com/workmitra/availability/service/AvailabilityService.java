package com.workmitra.availability.service;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.availability.dto.AvailabilityDtos.Period;
import com.workmitra.availability.dto.AvailabilityDtos.Schedule;
import com.workmitra.availability.dto.AvailabilityDtos.Shift;
import com.workmitra.availability.dto.AvailabilityDtos.Slot;
import com.workmitra.availability.dto.AvailabilityDtos.TimeOff;
import com.workmitra.availability.repository.AvailabilityRepository;
import com.workmitra.availability.repository.AvailabilityRepository.StoredSlot;
import com.workmitra.worker.dto.WorkerRequests;
import com.workmitra.worker.dto.WorkerRequests.Paging;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.service.WorkerService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AvailabilityService {
    private final WorkerService workers;
    private final AvailabilityRepository availability;

    public AvailabilityService(WorkerService workers, AvailabilityRepository availability) {
        this.workers = workers;
        this.availability = availability;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Schedule schedules(long userId) {
        return loadSchedule(workers.ownerId(userId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Schedule replace(long userId, List<Shift> shifts) {
        long workerId = workers.lockOwnerId(userId);
        var additions = new LinkedHashSet<>(shifts);
        var removed = new ArrayList<Long>();
        for (StoredSlot saved : availability.slots(workerId)) {
            if (!saved.active() || !additions.remove(saved.shift())) {
                removed.add(saved.id());
            }
        }
        availability.deleteSlots(workerId, removed);
        try {
            availability.insertSlots(workerId, additions);
        } catch (DataAccessException failure) {
            if (failure.getCause() instanceof SQLException sql && "23P01".equals(sql.getSQLState())) {
                throw WorkerRequests.issue("slots", "INVALID_VALUE");
            }
            throw failure;
        }
        return loadSchedule(workerId);
    }

    private Schedule loadSchedule(long workerId) {
        return new Schedule(availability.slots(workerId).stream()
                .filter(StoredSlot::active)
                .map(saved -> new Slot(Long.toString(saved.id()), saved.shift().dayOfWeek(),
                        saved.shift().startTime(), saved.shift().endTime()))
                .toList());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<TimeOff> timeOff(long userId, Paging paging) {
        return availability.timeOff(workers.ownerId(userId), paging);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TimeOff createTimeOff(long userId, Period period) {
        long workerId = workers.lockOwnerId(userId);
        if (!availability.validPeriod(period)) {
            throw WorkerRequests.issue("endAt", "INVALID_VALUE");
        }
        if (availability.overlaps(workerId, period)) {
            throw new ApiException(Error.TIME_OFF_CONFLICT);
        }
        try {
            return availability.insertTimeOff(workerId, period);
        } catch (DuplicateKeyException failure) {
            throw new ApiException(Error.TIME_OFF_CONFLICT);
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteTimeOff(long userId, long id) {
        long workerId = workers.lockOwnerId(userId);
        if (!availability.deleteTimeOff(workerId, id)) {
            throw new ApiException(Error.TIME_OFF_NOT_FOUND);
        }
    }
}
