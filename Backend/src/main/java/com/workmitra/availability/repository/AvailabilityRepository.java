package com.workmitra.availability.repository;

import com.workmitra.availability.dto.AvailabilityDtos.Period;
import com.workmitra.availability.dto.AvailabilityDtos.Shift;
import com.workmitra.availability.dto.AvailabilityDtos.TimeOff;
import com.workmitra.worker.dto.WorkerRequests.Paging;
import com.workmitra.worker.dto.WorkerResponses.Page;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AvailabilityRepository {
    public record StoredSlot(long id, Shift shift, boolean active) {}

    private final JdbcTemplate jdbc;

    public AvailabilityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<StoredSlot> slots(long workerId) {
        return jdbc.query("""
                SELECT id, day_of_week, is_active,
                       (extract(epoch FROM start_time) / 60)::integer AS start_minute,
                       (extract(epoch FROM end_time) / 60)::integer AS end_minute
                FROM worker_schedules
                WHERE worker_id = ?
                ORDER BY day_of_week, start_time, id
                """, (row, index) -> new StoredSlot(row.getLong("id"),
                new Shift(row.getInt("day_of_week"), row.getInt("start_minute"), row.getInt("end_minute")),
                row.getBoolean("is_active")), workerId);
    }

    public void deleteSlots(long workerId, List<Long> ids) {
        jdbc.batchUpdate("DELETE FROM worker_schedules WHERE worker_id = ? AND id = ?", ids, 100,
                (statement, id) -> {
                    statement.setLong(1, workerId);
                    statement.setLong(2, id);
                });
    }

    public void insertSlots(long workerId, Collection<Shift> shifts) {
        jdbc.batchUpdate("""
                INSERT INTO worker_schedules (worker_id, day_of_week, start_time, end_time, is_active)
                VALUES (?, ?, CAST(? AS time), CAST(? AS time), true)
                """, shifts, 100, (statement, shift) -> {
            statement.setLong(1, workerId);
            statement.setInt(2, shift.dayOfWeek());
            statement.setString(3, shift.startTime());
            statement.setString(4, shift.endTime());
        });
    }

    private static final String COMMITTED = """
            FROM booking_workers a JOIN bookings b ON b.id = a.booking_id
            JOIN service_requests r ON r.id = b.service_request_id
            WHERE a.worker_id = ? AND a.assignment_status IN ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING')
            """;

    // The caller holds the profile lock. Check the replacement as a whole, using
    // the same daily coverage function as the deferred V4 constraint.
    public void verifyCommittedCoverage(long workerId) {
        jdbc.query("SELECT check_booking_coverage(a.worker_id, r) " + COMMITTED,
                (org.springframework.jdbc.core.RowCallbackHandler) row -> {}, workerId);
    }

    public boolean conflictsWithWork(long workerId, Period period) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT 1 " + COMMITTED + """
                AND EXISTS (SELECT FROM booking_work_intervals(r) w
                            WHERE w.work_period && tstzrange(?, ?, '[)')))
                """, Boolean.class, workerId, period.startAt(), period.endAt());
    }

    public Page<TimeOff> timeOff(long workerId, Paging paging) {
        // PostgreSQL now() is fixed for the lifetime of the read transaction.
        String filter = " FROM worker_time_off WHERE worker_id = ? AND end_at > now()";
        long count = jdbc.queryForObject("SELECT count(*)" + filter, Long.class, workerId);
        var items = jdbc.query("SELECT id, start_at, end_at, reason" + filter
                + " ORDER BY start_at, id LIMIT ? OFFSET ?", AvailabilityRepository::timeOff,
                workerId, paging.pageSize(), paging.offset());
        return paging.result(items, count);
    }

    public boolean validPeriod(Period period) {
        // Compare at the same precision as the stored timestamptz values.
        return jdbc.queryForObject("""
                SELECT ?::timestamptz < ?::timestamptz AND ?::timestamptz > now()
                """, Boolean.class, period.startAt(), period.endAt(), period.endAt());
    }

    public boolean overlaps(long workerId, Period period) {
        return jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM worker_time_off
                    WHERE worker_id = ? AND start_at < ? AND end_at > ?
                )
                """, Boolean.class, workerId, period.endAt(), period.startAt());
    }

    public TimeOff insertTimeOff(long workerId, Period period) {
        return jdbc.queryForObject("""
                INSERT INTO worker_time_off (worker_id, start_at, end_at, reason)
                VALUES (?, ?, ?, ?)
                RETURNING id, start_at, end_at, reason
                """, AvailabilityRepository::timeOff, workerId, period.startAt(), period.endAt(), period.reason());
    }

    public boolean deleteTimeOff(long workerId, long id) {
        return jdbc.update("DELETE FROM worker_time_off WHERE worker_id = ? AND id = ?", workerId, id) == 1;
    }

    private static TimeOff timeOff(ResultSet row, int index) throws SQLException {
        return TimeOff.from(row.getLong("id"), row.getObject("start_at", OffsetDateTime.class),
                row.getObject("end_at", OffsetDateTime.class), row.getString("reason"));
    }
}
