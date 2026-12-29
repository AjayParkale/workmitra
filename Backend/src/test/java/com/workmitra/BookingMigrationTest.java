package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class BookingMigrationTest {
    private static final List<String> V3_TABLES = List.of("users", "worker_profiles", "service_categories",
            "skills", "worker_skills", "worker_schedules", "worker_time_off");
    private static final String REQUEST = """
            INSERT INTO service_requests (customer_id, description, skill_id, work_type, start_at, end_at,
                daily_start_time, daily_end_time, address, requirements_confirmed_at, status)
            SELECT 1, 'Repair the kitchen pipe', id, 'HOME_SERVICE',
                '2030-06-03 08:00+05:30', '2030-06-04 17:00+05:30',
                '08:00','17:00','12 River Road', now(), 'OPEN' FROM skills WHERE name = 'Plumbing'
            """;
    private static final String ACCEPT = """
            UPDATE booking_workers SET response_status='ACCEPTED', assignment_status='CONFIRMED',
                responded_at=clock_timestamp(),
                reserved_period=tstzrange('2030-06-03 08:00+05:30','2030-06-04 17:00+05:30','[)')
            WHERE id=
            """;
    private static final String BLOCK = """
            INSERT INTO worker_time_off(worker_id,start_at,end_at)
            VALUES (1,'2030-06-04 09:00+05:30','2030-06-04 10:00+05:30')
            """;
    private static final String QUOTE = "INSERT INTO quotations(booking_worker_id,amount) VALUES (1,850)";
    private static final String APPROVE = "UPDATE quotations SET status='APPROVED',approved_at=now() WHERE id=";
    private TestDatabase database;
    private Connection connection;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws SQLException {
        database = TestDatabase.fromEnvironment();
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (connection != null) connection.close();
        if (database != null) database.dropSchema();
    }

    private Flyway flyway(String version) {
        return Flyway.configure().dataSource(database.url(), database.username(), database.password())
                .schemas(database.schema()).target(version).load();
    }

    private void connect() throws SQLException {
        connection = database.connect();
        connection.setSchema(database.schema());
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO users(full_name,email,phone_e164,password_hash,role) VALUES
                ('Test Customer','customer@example.test','+919876543210',repeat('x',60),'CUSTOMER'),
                ('Test Worker','worker@example.test','+919876543211',repeat('x',60),'WORKER')
                """);
        jdbc.update("INSERT INTO worker_profiles(user_id,city,area) VALUES (2,'Pune','Central')");
        jdbc.update("INSERT INTO worker_skills(worker_id,skill_id) SELECT 1,id FROM skills WHERE name='Plumbing'");
        jdbc.update("""
                INSERT INTO worker_schedules(worker_id,day_of_week,start_time,end_time) VALUES
                (1,1,'08:00','12:00'),(1,1,'12:00','17:00'),(1,2,'08:00','17:00')
                """);
        jdbc.update("""
                INSERT INTO worker_time_off(worker_id,start_at,end_at)
                VALUES (1,'2030-06-03 17:00+05:30','2030-06-04 08:00+05:30')
                """);
    }

    private void install() throws SQLException {
        flyway("4").migrate();
        connect();
        seed();
    }

    private void write(String... commands) throws SQLException {
        connection.setAutoCommit(false);
        try (var statement = connection.createStatement()) {
            for (String command : commands) statement.executeUpdate(command);
            connection.commit();
        } catch (SQLException ex) {
            connection.rollback();
            throw ex;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private void rejects(String state, String... commands) {
        assertThat(assertThrows(SQLException.class, () -> write(commands)).getSQLState()).isEqualTo(state);
    }

    private void invite(int id) throws SQLException {
        write(REQUEST, "INSERT INTO bookings(service_request_id) VALUES (" + id + ")",
                "INSERT INTO booking_workers(booking_id,worker_id) VALUES (" + id + ",1)",
                "UPDATE service_requests SET status='BOOKING_IN_PROGRESS' WHERE id=" + id);
    }

    private void accept(int id) throws SQLException {
        write(ACCEPT + id, "UPDATE bookings SET status='ACCEPTED' WHERE id=" + id);
    }

    private void start() throws SQLException {
        invite(1);
        accept(1);
        write(QUOTE, APPROVE + 1);
        write("UPDATE booking_workers SET assignment_status='IN_PROGRESS',started_at=now()",
                "UPDATE bookings SET status='IN_PROGRESS'");
    }

    @Test
    void freshInstallationHasOnlyApprovedTablesAndDeferredCoverage() throws SQLException {
        var migration = flyway("4");
        assertThat(migration.migrate().migrationsExecuted).isEqualTo(4);
        migration.validate();
        assertThat(migration.migrate().migrationsExecuted).isZero();
        connect();
        assertThat(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema=? AND table_name <> 'flyway_schema_history'
                """, String.class, database.schema())).containsExactlyInAnyOrderElementsOf(
                java.util.stream.Stream.concat(V3_TABLES.stream(), java.util.stream.Stream.of("service_requests",
                        "bookings","booking_workers","quotations","job_completions","booking_events")).toList());
        assertThat(jdbc.queryForList("""
                SELECT opc.opcname FROM pg_constraint c JOIN pg_index i ON i.indexrelid=c.conindid
                JOIN pg_opclass opc ON opc.oid=ANY(i.indclass)
                WHERE c.conrelid='booking_workers'::regclass AND c.contype='x'
                """, String.class)).containsExactlyInAnyOrder("gist_int8_ops","range_ops");
        assertThat(jdbc.queryForObject("""
                SELECT tgdeferrable AND tginitdeferred FROM pg_trigger
                WHERE tgrelid='worker_schedules'::regclass AND tgname='worker_schedules_booking_coverage'
                """, Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo(database.schema());
    }

    private List<String> rows(String table) {
        return jdbc.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class);
    }

    @Test
    void upgradePreservesEveryV3Table() throws SQLException {
        flyway("3").migrate();
        connect();
        seed();
        var before = V3_TABLES.stream().map(this::rows).toList();
        assertThat(flyway("4").migrate().migrationsExecuted).isEqualTo(1);
        assertThat(V3_TABLES.stream().map(this::rows).toList()).isEqualTo(before);
        invite(1);
        accept(1);
    }

    @Test
    void checksDatesCoordinatesMoneyAndImmutableRequirements() throws SQLException {
        install();
        rejects("23514", REQUEST.replace("08:00+05:30", "17:00+05:30"));
        rejects("23514", REQUEST.replace("17:00+05:30", "08:00+05:30"));
        rejects("23514", REQUEST.replace("08:00+05:30", "08:00:01+05:30"));
        rejects("23514", REQUEST.replace("2030-06-04 17:00+05:30", "infinity"));
        write(REQUEST);
        rejects("23514", "UPDATE service_requests SET latitude=10");
        rejects("23514", "UPDATE service_requests SET budget_amount='NaN'");
        rejects("23514", "UPDATE service_requests SET address='New address'");
        rejects("23514", "UPDATE service_requests SET status='FULFILLED'");
    }

    @Test
    void checksEligibilityOneActiveAttemptAndFrozenReservations() throws SQLException {
        install();
        invite(1);
        rejects("23505", "INSERT INTO bookings(service_request_id) VALUES (1)");
        write("UPDATE worker_profiles SET verification_status='REJECTED'");
        rejects("23514", ACCEPT + 1);
        write("UPDATE worker_profiles SET verification_status='UNVERIFIED'");
        rejects("23514", ACCEPT.replace("17:00+05:30","18:00+05:30") + 1);
        accept(1);
        rejects("23514", "UPDATE booking_workers SET reserved_period=NULL");
        rejects("23514", "UPDATE service_requests SET daily_end_time='18:00'");
        rejects("23514", "UPDATE bookings SET status='IN_PROGRESS'");
        rejects("23514", "UPDATE booking_workers SET assignment_status='IN_PROGRESS',started_at=now()");
    }

    @Test
    void scheduleReplacementChecksFinalUnionAndTimeOffOnlyDuringWork() throws SQLException {
        install();
        invite(1);
        accept(1);
        String remove = "DELETE FROM worker_schedules WHERE day_of_week=1";
        String replace = "INSERT INTO worker_schedules(worker_id,day_of_week,start_time,end_time) VALUES (1,1,'08:00','17:00')";
        write(remove, replace);
        rejects("23514", remove, replace.replace("17:00","16:59"));
        rejects("23514", "UPDATE worker_schedules SET is_active=false WHERE day_of_week=2");
        rejects("23514", BLOCK);
        rejects("23514", "UPDATE worker_time_off SET end_at='2030-06-04 08:01+05:30'");
        assertThat(rows("worker_schedules")).hasSize(2);
        assertThat(rows("worker_time_off")).hasSize(1);
    }

    @Test
    void midnightEndExcludesTheNextDateAndPreservesTime24() throws SQLException {
        install();
        write("UPDATE worker_schedules SET end_time='24:00' WHERE day_of_week=1 AND start_time='12:00'",
                "DELETE FROM worker_schedules WHERE day_of_week=2",
                "DELETE FROM worker_time_off",
                REQUEST.replace("2030-06-04 17:00+05:30","2030-06-04 00:00+05:30").replace("'17:00'","'24:00'"),
                "INSERT INTO bookings(service_request_id) VALUES (1)",
                "INSERT INTO booking_workers(booking_id,worker_id) VALUES (1,1)",
                "UPDATE service_requests SET status='BOOKING_IN_PROGRESS'");
        write(ACCEPT.replace("17:00+05:30","00:00+05:30") + 1, "UPDATE bookings SET status='ACCEPTED'");
        rejects("23514", "DELETE FROM worker_schedules WHERE end_time='24:00'");
    }

    @Test
    void cancellationRequiresEventAndReleasesOnlyActiveReservation() throws SQLException {
        install();
        invite(1);
        accept(1);
        String assignment = """
                UPDATE booking_workers SET assignment_status='CANCELLED', cancelled_at=now(),
                cancelled_by_user_id=1,cancellation_reason='Changed plans'
                """;
        String booking = "UPDATE bookings SET status='CANCELLED',cancelled_at=now()";
        String reopen = "UPDATE service_requests SET status='OPEN'";
        rejects("23514", assignment, booking, reopen);
        write(assignment, booking, reopen, """
                INSERT INTO booking_events(booking_id,actor_user_id,event_type,note)
                VALUES (1,1,'CANCELLED','Changed plans')
                """);
        rejects("23514", "UPDATE booking_events SET note='Changed'");
        rejects("23514", "DELETE FROM booking_events");
        rejects("23514", "UPDATE bookings SET status='REQUESTED',cancelled_at=NULL");
        write("INSERT INTO bookings(service_request_id) VALUES (1)",
                "INSERT INTO booking_workers(booking_id,worker_id) VALUES (2,1)",
                "UPDATE service_requests SET status='BOOKING_IN_PROGRESS'");
        accept(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking_workers WHERE reserved_period IS NOT NULL",
                Integer.class)).isEqualTo(2);
        rejects("23503", "INSERT INTO booking_events(booking_id,booking_worker_id,event_type) VALUES (2,1,'INVITED')");
    }

    @Test
    void revisionsKeepApprovalUntilReplacementAndCannotBranchOrCycle() throws SQLException {
        install();
        invite(1);
        accept(1);
        rejects("23514", QUOTE.replace("850","'NaN'"));
        write(QUOTE);
        long first = jdbc.queryForObject("SELECT id FROM quotations", Long.class);
        write(APPROVE + first);
        var approvedAt = jdbc.queryForObject("SELECT approved_at FROM quotations", java.sql.Timestamp.class);
        String revision = "INSERT INTO quotations(booking_worker_id,amount,replaces_quotation_id) VALUES (1,900,";
        write(revision + first + ")");
        rejects("23514", "UPDATE quotations SET amount=99 WHERE id=" + first);
        rejects("23514", "UPDATE quotations SET replaces_quotation_id=" + (first + 1) + " WHERE id=" + first);
        rejects("23505", APPROVE + (first + 1));
        write("UPDATE quotations SET status='REJECTED' WHERE id=" + (first + 1));
        rejects("23505", revision + first + ")");
        write(revision + (first + 1) + ")");
        long latest = jdbc.queryForObject("SELECT max(id) FROM quotations", Long.class);
        String supersede = "UPDATE quotations SET status='SUPERSEDED' WHERE id=" + first;
        rejects("23514", supersede);
        write(supersede, APPROVE + latest);
        assertThat(jdbc.queryForObject("SELECT approved_at FROM quotations WHERE id=" + first,
                java.sql.Timestamp.class)).isEqualTo(approvedAt);
        assertThat(jdbc.queryForList("SELECT status FROM quotations ORDER BY id", String.class))
                .containsExactly("SUPERSEDED","REJECTED","APPROVED");
    }

    @Test
    void disputeAndReportAgainReuseOneCompletionAndKeepHistory() throws SQLException {
        install();
        start();
        String pending = "UPDATE booking_workers SET assignment_status='COMPLETION_PENDING'";
        String waiting = "UPDATE bookings SET status='COMPLETION_PENDING'";
        String report = "INSERT INTO job_completions(booking_worker_id,completion_notes) VALUES (1,'First')";
        rejects("23514", report);
        write(pending, waiting, report, """
                INSERT INTO booking_events(booking_id,booking_worker_id,actor_user_id,event_type,note)
                VALUES (1,1,2,'COMPLETION_REPORTED','First')
                """);
        rejects("23505", report);
        rejects("23514", "UPDATE bookings SET status='CANCELLED',cancelled_at=now()");
        write("UPDATE job_completions SET confirmation_status='DISPUTED'",
                "UPDATE booking_workers SET assignment_status='IN_PROGRESS'",
                "UPDATE bookings SET status='IN_PROGRESS'", """
                INSERT INTO booking_events(booking_id,booking_worker_id,actor_user_id,event_type,note,previous_status,new_status)
                VALUES (1,1,1,'REJECTED','Leak remains','COMPLETION_PENDING','IN_PROGRESS')
                """);
        write(pending, waiting, """
                UPDATE job_completions SET confirmation_status='REPORTED', customer_confirmed_at=NULL,
                worker_reported_at=clock_timestamp(),completion_notes='Second'
                """, """
                INSERT INTO booking_events(booking_id,booking_worker_id,actor_user_id,event_type,note,occurred_at)
                SELECT 1,1,2,'COMPLETION_REPORTED',completion_notes,worker_reported_at FROM job_completions
                """);
        write("UPDATE job_completions SET confirmation_status='CONFIRMED',customer_confirmed_at=now()",
                "UPDATE booking_workers SET assignment_status='COMPLETED'",
                "UPDATE bookings SET status='COMPLETED'",
                "UPDATE service_requests SET status='FULFILLED'");
        assertThat(rows("job_completions")).hasSize(1);
        assertThat(jdbc.queryForList("SELECT note FROM booking_events ORDER BY id", String.class))
                .containsExactly("First","Leak remains","Second");
        rejects("23514", "DELETE FROM job_completions");
        rejects("23514", "UPDATE job_completions SET confirmation_status='DISPUTED',customer_confirmed_at=NULL");
        rejects("23514", "INSERT INTO bookings(service_request_id) VALUES (1)");
    }

    @Test
    void concurrentAcceptancesCannotReserveOverlappingPeriods() throws Exception {
        install();
        invite(1);
        invite(2);
        race(List.of(ACCEPT + 1, "UPDATE bookings SET status='ACCEPTED' WHERE id=1"),
                List.of(ACCEPT + 2, "UPDATE bookings SET status='ACCEPTED' WHERE id=2"), "23P01");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE status='ACCEPTED'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void concurrentTimeOffCannotInvalidateAcceptance() throws Exception {
        install();
        invite(1);
        race(List.of(ACCEPT + 1, "UPDATE bookings SET status='ACCEPTED'"), List.of(BLOCK), "23514");
        assertThat(rows("worker_time_off")).hasSize(1);
    }

    @Test
    void acceptanceRechecksCoverageAfterConcurrentScheduleChange() throws Exception {
        install();
        invite(1);
        race(List.of("DELETE FROM worker_schedules WHERE day_of_week=2"),
                List.of(ACCEPT + 1, "UPDATE bookings SET status='ACCEPTED'"), "23514");
        assertThat(jdbc.queryForObject("SELECT status FROM bookings", String.class)).isEqualTo("REQUESTED");
    }

    private void race(List<String> first, List<String> second, String expectedState) throws Exception {
        connection.setAutoCommit(false);
        try (var other = database.connect(); var pool = Executors.newSingleThreadExecutor();
                var primary = connection.createStatement(); var competing = other.createStatement()) {
            other.setSchema(database.schema());
            other.setAutoCommit(false);
            competing.execute("SET LOCAL lock_timeout='8s'");
            int pid;
            try (var result = competing.executeQuery("SELECT pg_backend_pid()")) {
                result.next();
                pid = result.getInt(1);
            }
            for (var sql : first) primary.executeUpdate(sql);
            var outcome = pool.submit(() -> {
                try {
                    for (var sql : second) competing.executeUpdate(sql);
                    other.commit();
                    return "committed";
                } catch (SQLException ex) {
                    other.rollback();
                    return ex.getSQLState();
                }
            });
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            boolean blocked = false;
            while (!blocked && !outcome.isDone() && System.nanoTime() < deadline) {
                blocked = jdbc.queryForObject("SELECT pg_backend_pid() = ANY(pg_blocking_pids(?))", Boolean.class, pid);
                if (!blocked) Thread.sleep(10);
            }
            connection.commit();
            assertThat(blocked).isTrue();
            assertThat(outcome.get(10, TimeUnit.SECONDS)).isEqualTo(expectedState);
        } finally {
            connection.rollback();
            connection.setAutoCommit(true);
        }
    }
}
