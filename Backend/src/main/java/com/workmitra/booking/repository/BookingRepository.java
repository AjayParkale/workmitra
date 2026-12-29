package com.workmitra.booking.repository;

import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.repository.AccountRepository.Status;
import com.workmitra.availability.dto.AvailabilityDtos.Shift;
import com.workmitra.booking.dto.BookingRequests.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BookingRepository {
    public record Keys(long request, long customer, long worker, long workerUser, long skill,
            long booking, long assignment) {}
    public record State(Keys keys, String booking, String assignment, String response, OffsetDateTime now) {}
    public record Price(long id, String status) {}
    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;

    public BookingRepository(JdbcTemplate jdbc, AccountRepository accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    public OffsetDateTime now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
    }

    public void lockActor(Identity actor) {
        var current = accounts.lockIdentity(actor.id()).orElseThrow(() -> new ApiException(Error.UNAUTHORIZED));
        if (current.status() != Status.ACTIVE) throw new ApiException(Error.ACCOUNT_INACTIVE);
        if (current.role() != actor.role()) throw new ApiException(Error.FORBIDDEN);
    }

    public String lockSkill(long skillId) {
        jdbc.queryForList("""
                SELECT id FROM service_categories WHERE id=(SELECT category_id FROM skills WHERE id=?)
                ORDER BY id FOR SHARE
                """, Long.class, skillId);
        jdbc.queryForList("SELECT id FROM skills WHERE id=? ORDER BY id FOR SHARE", Long.class, skillId);
        return jdbc.queryForList("""
                SELECT c.slug FROM skills s JOIN service_categories c ON c.id=s.category_id
                WHERE s.id=? AND s.is_active AND c.is_active
                """, String.class, skillId).stream().findFirst().orElse(null);
    }

    public long createRequest(Identity actor, Requirements r, OffsetDateTime now) {
        return jdbc.queryForObject("""
                INSERT INTO service_requests(customer_id, description, skill_id, work_type, workers_required,
                    start_at, end_at, daily_start_time, daily_end_time, budget_amount, address, latitude, longitude,
                    requirements_confirmed_at, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, 1, ?, ?, CAST(? AS time), CAST(? AS time), ?, ?, ?, ?, ?, 'OPEN', ?, ?)
                RETURNING id
                """, Long.class, actor.id(), r.description(), r.skillId(), r.workType(), r.startAt(), r.endAt(),
                Shift.format(r.dailyStart()), Shift.format(r.dailyEnd()), r.budget(), r.address(), r.latitude(),
                r.longitude(), now, now, now);
    }

    private Keys invitationKeys(Identity actor, Invitation invite) {
        long skill = jdbc.queryForList("SELECT skill_id FROM service_requests WHERE id=? AND customer_id=?",
                Long.class, invite.serviceRequestId(), actor.id()).stream().findFirst()
                .orElseThrow(() -> new ApiException(Error.SERVICE_REQUEST_NOT_FOUND));
        long user = jdbc.queryForList("SELECT user_id FROM worker_profiles WHERE id=?", Long.class, invite.workerId())
                .stream().findFirst().orElseThrow(() -> new ApiException(Error.WORKER_NOT_FOUND));
        return new Keys(invite.serviceRequestId(), actor.id(), invite.workerId(), user, skill, 0, 0);
    }

    private Keys bookingKeys(Identity actor, long booking) {
        String owner = actor.role() == Role.CUSTOMER ? "r.customer_id" : "p.user_id";
        return jdbc.query("""
                SELECT r.id, r.customer_id, p.id, p.user_id, r.skill_id, b.id, a.id
                FROM bookings b JOIN service_requests r ON r.id=b.service_request_id
                JOIN booking_workers a ON a.booking_id=b.id JOIN worker_profiles p ON p.id=a.worker_id
                WHERE r.workers_required=1 AND b.id=? AND
                """ + owner + "=?", (r, i) -> new Keys(r.getLong(1), r.getLong(2), r.getLong(3), r.getLong(4),
                r.getLong(5), r.getLong(6), r.getLong(7)), booking, actor.id()).stream().findFirst()
                .orElseThrow(() -> new ApiException(Error.BOOKING_NOT_FOUND));
    }

    public long quotationBooking(Identity actor, long quotation) {
        return jdbc.queryForList("""
                SELECT b.id FROM quotations q JOIN booking_workers a ON a.id=q.booking_worker_id
                JOIN bookings b ON b.id=a.booking_id JOIN service_requests r ON r.id=b.service_request_id
                WHERE q.id=? AND r.customer_id=? AND r.workers_required=1
                """, Long.class, quotation, actor.id()).stream().findFirst()
                .orElseThrow(() -> new ApiException(Error.QUOTATION_NOT_FOUND));
    }

    private void lockParticipants(Identity actor, Keys keys, boolean checkSkill) {
        jdbc.queryForList("SELECT id FROM users WHERE id IN (?,?) ORDER BY id FOR UPDATE",
                Long.class, keys.customer(), keys.workerUser());
        lockActor(actor);
        jdbc.queryForList("SELECT id FROM worker_profiles WHERE id=? FOR UPDATE", Long.class, keys.worker());
        if (checkSkill) lockSkill(keys.skill());
        jdbc.queryForList("SELECT id FROM service_requests WHERE id=? FOR UPDATE", Long.class, keys.request());
    }

    public Keys lockInvitation(Identity actor, Invitation invite) {
        Keys keys = invitationKeys(actor, invite);
        lockParticipants(actor, keys, true);
        if (!keys.equals(invitationKeys(actor, invite))) throw new ApiException(Error.REQUEST_NOT_BOOKABLE);
        return keys;
    }

    public State lockBooking(Identity actor, long booking, Long assignment, boolean checkSkill) {
        Keys keys = bookingKeys(actor, booking);
        lockParticipants(actor, keys, checkSkill);
        jdbc.queryForList("SELECT id FROM bookings WHERE id=? FOR UPDATE", Long.class, booking);
        jdbc.queryForList("SELECT id FROM booking_workers WHERE booking_id=? ORDER BY id FOR UPDATE", Long.class, booking);
        if (!keys.equals(bookingKeys(actor, booking))) throw new ApiException(Error.BOOKING_NOT_FOUND);
        if (assignment != null && assignment != keys.assignment()) throw new ApiException(Error.ASSIGNMENT_NOT_FOUND);
        jdbc.queryForList("SELECT id FROM quotations WHERE booking_worker_id=? ORDER BY id FOR UPDATE",
                Long.class, keys.assignment());
        jdbc.queryForList("SELECT id FROM job_completions WHERE booking_worker_id=? FOR UPDATE",
                Long.class, keys.assignment());
        return jdbc.queryForObject("""
                SELECT b.status, a.assignment_status, a.response_status, clock_timestamp()
                FROM bookings b JOIN booking_workers a ON a.booking_id=b.id WHERE a.id=?
                """, (r, i) -> new State(keys, r.getString(1), r.getString(2), r.getString(3),
                r.getObject(4, OffsetDateTime.class)), keys.assignment());
    }

    public boolean activeAttempt(long request) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT FROM bookings WHERE service_request_id=?
                AND status IN ('REQUESTED','ACCEPTED','IN_PROGRESS','COMPLETION_PENDING'))
                """, Boolean.class, request);
    }

    public boolean bookable(Keys keys, OffsetDateTime now, String status) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT FROM service_requests WHERE id=? AND status=? AND workers_required=1
                    AND requirements_confirmed_at IS NOT NULL AND start_at>?)
                """, Boolean.class, keys.request(), status, now);
    }

    public boolean eligible(Keys keys) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT FROM service_requests r JOIN users c ON c.id=r.customer_id
                    JOIN worker_profiles p ON p.id=? JOIN users u ON u.id=p.user_id
                    JOIN worker_skills ws ON ws.worker_id=p.id AND ws.skill_id=r.skill_id
                    JOIN skills s ON s.id=ws.skill_id JOIN service_categories cat ON cat.id=s.category_id
                    WHERE r.id=? AND c.account_status='ACTIVE' AND c.role='CUSTOMER'
                    AND u.account_status='ACTIVE' AND u.role='WORKER' AND p.verification_status<>'REJECTED'
                    AND s.is_active AND cat.is_active AND
                    ((r.work_type='HOME_SERVICE' AND cat.slug='home-services')
                    OR (r.work_type='AGRICULTURAL' AND cat.slug='agriculture')))
                """, Boolean.class, keys.worker(), keys.request());
    }

    public boolean reservationConflict(Keys keys) {
        jdbc.query("SELECT check_booking_coverage(?,r) FROM service_requests r WHERE r.id=?",
                (org.springframework.jdbc.core.RowCallbackHandler) row -> {}, keys.worker(), keys.request());
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT FROM booking_workers a JOIN service_requests r ON r.id=?
                    WHERE a.worker_id=? AND a.id<>? AND a.assignment_status IN
                    ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED')
                    AND a.reserved_period && tstzrange(r.start_at,r.end_at,'[)'))
                """, Boolean.class, keys.request(), keys.worker(), keys.assignment());
    }

    public long invite(Keys keys, OffsetDateTime now) {
        long booking = jdbc.queryForObject("""
                INSERT INTO bookings(service_request_id,created_at,updated_at) VALUES (?,?,?) RETURNING id
                """, Long.class, keys.request(), now, now);
        long assignment = jdbc.queryForObject("""
                INSERT INTO booking_workers(booking_id,worker_id,invited_at,created_at,updated_at)
                VALUES (?,?,?,?,?) RETURNING id
                """, Long.class, booking, keys.worker(), now, now, now);
        requestStatus(keys.request(), "BOOKING_IN_PROGRESS", now);
        event(booking, null, keys.customer(), "BOOKING_CREATED", null, "REQUESTED", null, now);
        event(booking, assignment, keys.customer(), "INVITED", null, "INVITED", null, now);
        return booking;
    }

    public void requestStatus(long id, String status, OffsetDateTime now) {
        jdbc.update("UPDATE service_requests SET status=?,updated_at=? WHERE id=?", status, now, id);
    }

    public void accept(State state) {
        jdbc.update("""
                UPDATE booking_workers SET response_status='ACCEPTED',assignment_status='CONFIRMED',
                    responded_at=?,updated_at=?,reserved_period=tstzrange(r.start_at,r.end_at,'[)')
                FROM service_requests r WHERE r.id=? AND booking_workers.id=?
                """, state.now(), state.now(), state.keys().request(), state.keys().assignment());
    }

    public void cancel(State state, Identity actor, String reason, boolean rejected) {
        jdbc.update("""
                UPDATE booking_workers SET assignment_status='CANCELLED',cancelled_at=?,cancelled_by_user_id=?,
                    cancellation_reason=?,response_status=?,responded_at=COALESCE(?,responded_at),updated_at=?
                WHERE id=?
                """, state.now(), actor.id(), reason, rejected ? "REJECTED" : state.response(),
                rejected ? state.now() : null, state.now(), state.keys().assignment());
        requestStatus(state.keys().request(), "OPEN", state.now());
    }

    public void transition(State state, String next) {
        jdbc.update("""
                UPDATE booking_workers SET assignment_status=?, started_at=COALESCE(?,started_at),updated_at=?
                WHERE id=?
                """, next, state.assignment().equals("CONFIRMED") ? state.now() : null,
                state.now(), state.keys().assignment());
    }

    public void bookingStatus(State state, String next) {
        jdbc.update("UPDATE bookings SET status=?,cancelled_at=?,updated_at=? WHERE id=?",
                next, next.equals("CANCELLED") ? state.now() : null, state.now(), state.keys().booking());
    }

    public void event(long booking, Long assignment, long actor, String type, String before, String after,
            String note, OffsetDateTime now) {
        jdbc.update("""
                INSERT INTO booking_events(booking_id,booking_worker_id,actor_user_id,event_type,previous_status,
                    new_status,note,occurred_at) VALUES (?,?,?,?,?,?,?,?)
                """, booking, assignment, actor, type, before, after, note, now);
    }

    public List<Price> prices(State state) {
        return jdbc.query("SELECT id,status FROM quotations WHERE booking_worker_id=? ORDER BY id",
                (r, i) -> new Price(r.getLong(1), r.getString(2)), state.keys().assignment());
    }

    public long quote(State state, Quote quote) {
        return jdbc.queryForObject("""
                INSERT INTO quotations(booking_worker_id,amount,details,replaces_quotation_id,created_at,updated_at)
                VALUES (?,?,?,?,?,?) RETURNING id
                """, Long.class, state.keys().assignment(), quote.amount(), quote.details(), quote.predecessor(),
                state.now(), state.now());
    }

    public void changePrice(State state, long id, String status) {
        jdbc.update("UPDATE quotations SET status=?,approved_at=COALESCE(?,approved_at),updated_at=? WHERE id=?",
                status, status.equals("APPROVED") ? state.now() : null, state.now(), id);
    }

    public void report(State state, String notes) {
        int updated = jdbc.update("""
                UPDATE job_completions SET confirmation_status='REPORTED',worker_reported_at=?,
                    customer_confirmed_at=NULL,completion_notes=?,updated_at=?
                WHERE booking_worker_id=? AND confirmation_status='DISPUTED'
                """, state.now(), notes, state.now(), state.keys().assignment());
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO job_completions(booking_worker_id,worker_reported_at,completion_notes,created_at,updated_at)
                    VALUES (?,?,?,?,?)
                    """, state.keys().assignment(), state.now(), notes, state.now(), state.now());
        }
    }

    public List<Long> reports(State state) {
        return jdbc.queryForList("""
                SELECT id FROM booking_events WHERE booking_worker_id=? AND event_type='COMPLETION_REPORTED'
                ORDER BY occurred_at,id
                """, Long.class, state.keys().assignment());
    }

    public void resolve(State state, boolean confirm) {
        jdbc.update("""
                UPDATE job_completions SET confirmation_status=?,customer_confirmed_at=?,updated_at=?
                WHERE booking_worker_id=?
                """, confirm ? "CONFIRMED" : "DISPUTED", confirm ? state.now() : null, state.now(),
                state.keys().assignment());
    }
}
