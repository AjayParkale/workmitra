package com.workmitra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class CatalogSeedMigrationTest {
    private TestDatabase database;
    private Connection connection;
    private JdbcTemplate jdbc;

    @BeforeEach
    void createV1Schema() throws SQLException {
        database = TestDatabase.fromEnvironment();
        flyway("1").migrate();
        connection = database.connect();
        connection.setSchema(database.schema());
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
    }

    @AfterEach
    void removeSchema() throws SQLException {
        try {
            if (connection != null) {
                connection.close();
            }
        } finally {
            if (database != null) {
                database.dropSchema();
            }
        }
    }

    @Test
    void seedsExactlyTheCatalogWithActiveFlagsAndV1Constraints() {
        var migration = flyway("2");
        assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
        migration.validate();
        assertThat(migration.info().current().getVersion().getVersion()).isEqualTo("2");
        assertThat(migration.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForList("SELECT slug || ':' || name FROM service_categories ORDER BY slug", String.class))
                .containsExactly("agriculture:Agriculture", "home-services:Home Services");
        assertThat(jdbc.queryForList("""
                SELECT c.slug || ':' || s.name FROM skills s JOIN service_categories c ON c.id = s.category_id
                ORDER BY c.slug, s.name
                """, String.class)).containsExactly("agriculture:Harvesting", "agriculture:Sowing",
                        "agriculture:Weeding", "home-services:Cleaning", "home-services:Electrical",
                        "home-services:Painting", "home-services:Plumbing", "home-services:Repair");
        assertThat(count("SELECT count(*) FROM service_categories WHERE id > 0 AND is_active")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM skills WHERE id > 0 AND is_active")).isEqualTo(8);
        assertThat(count("SELECT count(*) FROM worker_skills")).isZero();
        assertThat(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = ? AND table_name <> 'flyway_schema_history'
                """, String.class, database.schema()))
                .containsExactlyInAnyOrder("users", "worker_profiles", "service_categories", "skills", "worker_skills");

        rejects("INSERT INTO service_categories (name, slug) VALUES ('Other Name', 'agriculture')", "23505");
        rejects("INSERT INTO service_categories (name, slug) VALUES ('AGRICULTURE', 'other')", "23505");
        rejects("""
                INSERT INTO skills (category_id, name)
                SELECT id, 'HARVESTING' FROM service_categories WHERE slug = 'agriculture'
                """, "23505");
        rejects("INSERT INTO skills (category_id, name) VALUES (9223372036854775807, 'Other')", "23503");
    }

    @Test
    void upgradesExistingV1DataWithoutChangingCatalogRowsOrWorkerLinks() {
        long category = jdbc.queryForObject("""
                INSERT INTO service_categories (name, slug, is_active, created_at, updated_at)
                VALUES ('AGRICULTURE', 'agriculture', false, '2000-01-01 00:00:00+00', '2001-01-01 00:00:00+00') RETURNING id
                """, Long.class);
        long skill = jdbc.queryForObject("""
                INSERT INTO skills (category_id, name, is_active, created_at, updated_at)
                VALUES (?, 'harvesting', false, '2002-01-01 00:00:00+00', '2003-01-01 00:00:00+00') RETURNING id
                """, Long.class, category);
        jdbc.update("INSERT INTO skills (category_id, name) VALUES (?, 'Irrigation')", category);
        jdbc.update("INSERT INTO service_categories (name, slug) VALUES ('Custom', 'custom')");
        long user = jdbc.queryForObject("""
                INSERT INTO users (full_name, email, phone_e164, password_hash, role)
                VALUES ('Test Worker', 'legacy@example.test', '+919876543210', '01234567890123456789', 'WORKER')
                RETURNING id
                """, Long.class);
        long worker = jdbc.queryForObject("""
                INSERT INTO worker_profiles (user_id, city, area) VALUES (?, 'Pune', 'Kothrud') RETURNING id
                """, Long.class, user);
        jdbc.update("INSERT INTO worker_skills (worker_id, skill_id) VALUES (?, ?)", worker, skill);
        var before = List.of(
                jdbc.queryForList("SELECT * FROM service_categories ORDER BY id"),
                jdbc.queryForList("SELECT * FROM skills ORDER BY id"),
                jdbc.queryForList("SELECT * FROM worker_skills"),
                jdbc.queryForList("SELECT * FROM worker_profiles"),
                jdbc.queryForList("SELECT * FROM users"));

        flyway("2").migrate();

        assertThat(jdbc.queryForList("SELECT * FROM service_categories ORDER BY id")).containsAll(before.get(0));
        assertThat(jdbc.queryForList("SELECT * FROM skills ORDER BY id")).containsAll(before.get(1));
        assertThat(jdbc.queryForList("SELECT * FROM worker_skills")).isEqualTo(before.get(2));
        assertThat(jdbc.queryForList("SELECT * FROM worker_profiles")).isEqualTo(before.get(3));
        assertThat(jdbc.queryForList("SELECT * FROM users")).isEqualTo(before.get(4));
        assertThat(count("SELECT count(*) FROM service_categories")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM skills")).isEqualTo(9);
        assertThat(jdbc.queryForList("SELECT name FROM skills WHERE category_id = ? AND is_active", String.class, category))
                .containsExactlyInAnyOrder("Irrigation", "Sowing", "Weeding");
    }

    @ParameterizedTest
    @CsvSource({"AGRICULTURE, farm-work", "Farm Work, agriculture"})
    void detectsConflictingNamesAndSlugsAndRollsBack(String name, String slug) {
        jdbc.update("INSERT INTO service_categories (name, slug) VALUES (?, ?)", name, slug);
        var migration = flyway("2");

        assertThatThrownBy(migration::migrate).isInstanceOf(FlywayException.class)
                .hasMessageContaining("V2 catalog seed conflicts with existing service category slug " + slug);
        assertThat(migration.info().current().getVersion().getVersion()).isEqualTo("1");
        assertThat(jdbc.queryForList("SELECT slug FROM service_categories", String.class)).containsExactly(slug);
        assertThat(count("SELECT count(*) FROM skills")).isZero();
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(database.url(), database.username(), database.password())
                .schemas(database.schema()).target(target).load();
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private void rejects(String sql, String state) {
        assertThatThrownBy(() -> jdbc.update(sql)).isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        failure -> assertThat(failure.getSQLState()).isEqualTo(state));
    }
}
