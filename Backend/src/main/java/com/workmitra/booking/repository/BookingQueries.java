package com.workmitra.booking.repository;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.availability.dto.AvailabilityDtos.Shift;
import com.workmitra.booking.dto.BookingDtos.*;
import com.workmitra.worker.dto.WorkerRequests.Paging;
import com.workmitra.worker.dto.WorkerResponses.Page;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BookingQueries {
    private static final String FROM = """
            FROM bookings b JOIN service_requests r ON r.id=b.service_request_id
            JOIN booking_workers a ON a.booking_id=b.id
            JOIN worker_profiles p ON p.id=a.worker_id
            WHERE r.workers_required=1 AND
            """;
    private static final String TIMES = """
            (extract(epoch FROM r.daily_start_time)/60)::int AS first_minute,
            (extract(epoch FROM r.daily_end_time)/60)::int AS last_minute
            """;
    private static final Set<String> DISCLOSED = Set.of("CONFIRMED", "IN_PROGRESS", "COMPLETION_PENDING", "COMPLETED");
    private final JdbcTemplate jdbc;

    public BookingQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String owner(Identity actor) {
        return actor.role() == Role.CUSTOMER ? " r.customer_id=?" : " p.user_id=?";
    }

    public Page<Summary> mine(Identity actor, Paging paging) {
        String filter = FROM + owner(actor);
        long total = jdbc.queryForObject("SELECT count(*) " + filter, Long.class, actor.id());
        var items = jdbc.query("""
                SELECT b.id, b.service_request_id, b.status, b.created_at, r.skill_id, r.start_at, r.end_at,
                       a.id AS assignment_id, a.worker_id, a.response_status, a.assignment_status
                """ + filter + " ORDER BY b.created_at DESC, b.id DESC LIMIT ? OFFSET ?",
                (r, i) -> new Summary(r.getString("id"), r.getString("service_request_id"), r.getString("status"),
                        time(r, "created_at"), r.getString("skill_id"), time(r, "start_at"), time(r, "end_at"),
                        r.getString("assignment_id"), r.getString("worker_id"), r.getString("response_status"),
                        r.getString("assignment_status")), actor.id(), paging.pageSize(), paging.offset());
        return paging.result(items, total);
    }

    public ServiceRequest request(long id) {
        return jdbc.queryForObject("SELECT r.*, " + TIMES + " FROM service_requests r WHERE id=?", (r, i) ->
                new ServiceRequest(r.getString("id"), r.getString("status"), time(r, "requirements_confirmed_at"),
                        r.getString("description"), r.getString("skill_id"), r.getString("work_type"),
                        r.getInt("workers_required"), time(r, "start_at"), time(r, "end_at"),
                        Shift.format(r.getInt("first_minute")), Shift.format(r.getInt("last_minute")),
                        r.getBigDecimal("budget_amount"), r.getString("currency_code"), r.getString("address"),
                        r.getBigDecimal("latitude"), r.getBigDecimal("longitude")), id);
    }

    public Detail detail(Identity actor, long id) {
        String sql = """
                SELECT b.id AS booking_id, b.status AS booking_status, b.created_at AS booked_at,
                       b.cancelled_at AS booking_cancelled, r.*, a.id AS assignment_id, a.worker_id,
                       a.response_status, a.assignment_status, a.invited_at, a.responded_at, a.started_at,
                       lower(a.reserved_period) AS reserved_start, upper(a.reserved_period) AS reserved_end,
                       a.cancelled_at, a.cancellation_reason,
                       (SELECT role FROM users WHERE id=a.cancelled_by_user_id) AS cancelled_by,
                       (SELECT full_name FROM users WHERE id=p.user_id) AS worker_name,
                       (SELECT phone_e164 FROM users WHERE id=r.customer_id) AS customer_phone,
                """ + TIMES + FROM + owner(actor) + " AND b.id=?";
        return jdbc.query(sql, (r, i) -> {
            long assignment = r.getLong("assignment_id");
            boolean visible = actor.role() == Role.CUSTOMER || DISCLOSED.contains(r.getString("assignment_status"));
            Job job = new Job(r.getString("id"), r.getString("skill_id"), r.getString("work_type"),
                    r.getInt("workers_required"), privateText(r, "description", visible), time(r, "start_at"),
                    time(r, "end_at"), Shift.format(r.getInt("first_minute")), Shift.format(r.getInt("last_minute")),
                    r.getBigDecimal("budget_amount"), r.getString("currency_code"), privateText(r, "address", visible),
                    visible ? r.getBigDecimal("latitude") : null, visible ? r.getBigDecimal("longitude") : null,
                    privateText(r, "customer_phone", visible));
            String start = time(r, "reserved_start");
            var item = new Assignment(r.getString("assignment_id"), r.getString("worker_id"), r.getString("worker_name"),
                    r.getString("response_status"), r.getString("assignment_status"), time(r, "invited_at"),
                    time(r, "responded_at"), time(r, "started_at"),
                    start == null ? null : new Period(start, time(r, "reserved_end")), time(r, "cancelled_at"),
                    r.getString("cancelled_by"), privateText(r, "cancellation_reason", visible),
                    quotes(assignment, visible), completion(assignment, visible));
            return new Detail(r.getString("booking_id"), r.getString("booking_status"), time(r, "booked_at"),
                    time(r, "booking_cancelled"), job, List.of(item), events(id, assignment, visible));
        }, actor.id(), id).stream().findFirst().orElseThrow(() -> new ApiException(Error.BOOKING_NOT_FOUND));
    }

    private List<Quotation> quotes(long assignment, boolean visible) {
        return jdbc.query("SELECT * FROM quotations WHERE booking_worker_id=? ORDER BY id", (r, i) ->
                new Quotation(r.getString("id"), r.getBigDecimal("amount"), r.getString("currency_code"),
                        privateText(r, "details", visible), r.getString("status"), r.getString("payment_status"),
                        r.getString("replaces_quotation_id"), time(r, "created_at"), time(r, "approved_at")), assignment);
    }

    private Completion completion(long assignment, boolean visible) {
        return jdbc.query("SELECT * FROM job_completions WHERE booking_worker_id=?", (r, i) ->
                new Completion(r.getString("id"), time(r, "worker_reported_at"), time(r, "customer_confirmed_at"),
                        r.getString("confirmation_status"), privateText(r, "completion_notes", visible)), assignment)
                .stream().findFirst().orElse(null);
    }

    private List<Event> events(long booking, long assignment, boolean visible) {
        return jdbc.query("""
                SELECT e.*, u.role FROM booking_events e LEFT JOIN users u ON u.id=e.actor_user_id
                WHERE e.booking_id=? AND (e.booking_worker_id IS NULL OR e.booking_worker_id=?)
                ORDER BY e.occurred_at,e.id
                """, (r, i) -> new Event(r.getString("id"), r.getString("booking_worker_id"), r.getString("role"),
                r.getString("event_type"), r.getString("previous_status"), r.getString("new_status"),
                privateText(r, "note", visible), time(r, "occurred_at")), booking, assignment);
    }

    private static String privateText(ResultSet row, String column, boolean visible) throws SQLException {
        return visible ? row.getString(column) : null;
    }

    private static String time(ResultSet row, String name) throws SQLException {
        var value = row.getObject(name, OffsetDateTime.class);
        return value == null ? null : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                value.withOffsetSameInstant(ZoneOffset.ofHoursMinutes(5, 30)));
    }
}
