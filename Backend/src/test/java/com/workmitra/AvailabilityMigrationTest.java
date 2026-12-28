package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class AvailabilityMigrationTest {
    private TestDatabase database;
    private Connection connection;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws SQLException {
        database = TestDatabase.fromEnvironment();
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (connection != null) {
            connection.close();
        }
        if (database != null) {
            database.dropSchema();
        }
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

    @Test
    void freshMigrationCreatesOnlyApprovedTablesAndResolvesGistOutsideDisposableSchema() throws SQLException {
        Flyway migration = flyway("3");
        assertThat(migration.migrate().migrationsExecuted).isEqualTo(3);
        migration.validate();
        assertThat(migration.migrate().migrationsExecuted).isZero();
        connect();
        assertThat(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = ? AND table_name <> 'flyway_schema_history'
                """, String.class, database.schema())).containsExactlyInAnyOrder("users", "worker_profiles",
                "service_categories", "skills", "worker_skills", "worker_schedules", "worker_time_off");
        assertThat(jdbc.queryForObject("""
                SELECT n.nspname FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace
                WHERE e.extname = 'btree_gist'
                """, String.class)).isNotEqualTo(database.schema());
        assertThat(jdbc.queryForList("""
                SELECT opc.opcname FROM pg_constraint c JOIN pg_index i ON i.indexrelid = c.conindid
                JOIN pg_opclass opc ON opc.oid = ANY(i.indclass)
                WHERE c.conrelid = 'worker_schedules'::regclass AND c.contype = 'x'
                """, String.class)).containsExactlyInAnyOrder("gist_int8_ops", "gist_int2_ops", "range_ops");
        assertThat(jdbc.queryForList("""
                SELECT indexname FROM pg_indexes WHERE schemaname = ?
                """, String.class, database.schema())).contains("ix_worker_schedules_worker_day",
                "ix_worker_time_off_worker_period", "worker_schedules_active_window_excl",
                "worker_time_off_worker_period_key");
        assertThat(jdbc.queryForList("""
                SELECT conname FROM pg_constraint WHERE confrelid = 'worker_profiles'::regclass
                AND confdeltype = 'a'
                """, String.class)).contains("worker_schedules_worker_fkey", "worker_time_off_worker_fkey");
        assertThat(jdbc.queryForList("""
                SELECT table_name || '.' || column_name || ':' || data_type FROM information_schema.columns
                WHERE table_schema = ? AND table_name IN ('worker_schedules','worker_time_off')
                """, String.class, database.schema())).containsExactlyInAnyOrder(
                "worker_schedules.id:bigint", "worker_schedules.worker_id:bigint",
                "worker_schedules.day_of_week:smallint", "worker_schedules.start_time:time without time zone",
                "worker_schedules.end_time:time without time zone", "worker_schedules.is_active:boolean",
                "worker_schedules.created_at:timestamp with time zone", "worker_schedules.updated_at:timestamp with time zone",
                "worker_time_off.id:bigint", "worker_time_off.worker_id:bigint",
                "worker_time_off.start_at:timestamp with time zone", "worker_time_off.end_at:timestamp with time zone",
                "worker_time_off.reason:text", "worker_time_off.created_at:timestamp with time zone",
                "worker_time_off.updated_at:timestamp with time zone");
    }

    @Test
    void upgradePreservesUsersProfilesAndCatalogLinks() throws SQLException {
        flyway("2").migrate();
        connect();
        createWorker();
        jdbc.update("INSERT INTO worker_skills (worker_id, skill_id) SELECT 1, id FROM skills WHERE name = 'Plumbing'");
        var tables = List.of("users", "worker_profiles", "service_categories", "skills", "worker_skills");
        var before = tables.stream().map(this::rows).toList();
        assertThat(flyway("3").migrate().migrationsExecuted).isEqualTo(1);
        assertThat(tables.stream().map(this::rows).toList()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM skills", Integer.class)).isEqualTo(8);
    }

    @Test
    void enforcesScheduleBoundsAndHalfOpenActiveRanges() throws SQLException {
        flyway("3").migrate();
        connect();
        createWorker();
        String insert = "INSERT INTO worker_schedules (worker_id, day_of_week, start_time, end_time) VALUES ";
        jdbc.update(insert + "(1, 1, '00:00', '12:00'), (1, 1, '12:00', '24:00'), (1, 2, '00:00', '24:00')");
        assertThat(jdbc.queryForObject("""
                SELECT (extract(epoch FROM end_time) / 60)::integer FROM worker_schedules
                WHERE day_of_week = 1 AND start_time = '12:00' AND is_active
                """, Integer.class)).isEqualTo(1440);
        rejects("23P01", insert + "(1, 1, '11:59', '12:01')");
        jdbc.update("""
                INSERT INTO worker_schedules (worker_id, day_of_week, start_time, end_time, is_active)
                VALUES (1, 1, '11:59', '12:01', false)
                """);
        rejects("23503", insert + "(2, 1, '08:00', '09:00')");
        for (String values : List.of("(1,0,'08:00','09:00')", "(1,8,'08:00','09:00')",
                "(1,3,'09:00','09:00')", "(1,3,'10:00','09:00')", "(1,3,'08:00:01','09:00')",
                "(1,3,'08:00','09:00:00.001')")) {
            rejects("23514", insert + values);
        }
    }

    @Test
    void enforcesTimeOffBoundsAndExactUniqueness() throws SQLException {
        flyway("3").migrate();
        connect();
        createWorker();
        String insert = "INSERT INTO worker_time_off (worker_id, start_at, end_at, reason) VALUES ";
        String period = "(1,'2030-01-01T00:00:00Z','2030-01-02T00:00:00Z',NULL)";
        jdbc.update(insert + period);
        rejects("23505", insert + period);
        rejects("23503", insert + "(2,'2030-01-01','2030-01-02',NULL)");
        for (String values : List.of("(1,'2030-01-02','2030-01-02',NULL)", "(1,'2030-01-02','2030-01-01',NULL)",
                "(1,'-infinity','2030-01-02',NULL)", "(1,'2030-01-01','infinity',NULL)",
                "(1,'2030-01-03','2030-01-04',repeat('x',501))")) {
            rejects("23514", insert + values);
        }
        jdbc.update(insert + "(1,'2030-01-02','2030-01-03',repeat('x',500))");
    }

    private List<String> rows(String table) {
        return jdbc.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class);
    }

    private void createWorker() {
        jdbc.update("""
                INSERT INTO users (full_name, email, phone_e164, password_hash, role)
                VALUES ('Test Worker', 'worker@example.test', '+919876543210', repeat('x', 60), 'WORKER')
                """);
        jdbc.update("INSERT INTO worker_profiles (user_id, city, area) VALUES (1, 'Pune', 'Central')");
    }

    private void rejects(String state, String sql) {
        var error = assertThrows(SQLException.class, () -> {
            try (var statement = connection.prepareStatement(sql)) {
                statement.executeUpdate();
            }
        });
        assertThat(error.getSQLState()).isEqualTo(state);
    }
}
