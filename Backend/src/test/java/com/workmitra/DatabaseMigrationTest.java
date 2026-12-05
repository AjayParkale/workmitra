package com.workmitra;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Runs against a disposable schema in the explicitly configured PostgreSQL database. */
class DatabaseMigrationTest {
    private static final String URL = System.getenv("TEST_DB_URL");
    private static final String USER = System.getenv("TEST_DB_USERNAME");
    private static final String PASSWORD = System.getenv("TEST_DB_PASSWORD");
    private static final String SCHEMA = "test_" + UUID.randomUUID().toString().replace("-", "");
    private static Connection connection;

    @BeforeAll
    static void migrate() throws SQLException {
        if (URL == null || USER == null || PASSWORD == null) {
            throw new IllegalStateException("Set TEST_DB_URL, TEST_DB_USERNAME and TEST_DB_PASSWORD to run PostgreSQL integration tests");
        }
        Flyway.configure().dataSource(URL, USER, PASSWORD).schemas(SCHEMA).load().migrate();
        connection = DriverManager.getConnection(URL, USER, PASSWORD);
        connection.setSchema(SCHEMA);
    }

    @AfterAll
    static void cleanUp() throws SQLException {
        if (connection != null) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
            } finally {
                connection.close();
            }
        }
    }

    private void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private void rejects(String sql, String sqlState) {
        SQLException error = assertThrows(SQLException.class, () -> execute(sql));
        assertEquals(sqlState, error.getSQLState());
    }

    @Test
    void createsExactlyTheFiveApplicationTables() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT count(*) FROM information_schema.tables WHERE table_schema = '" + SCHEMA + "' AND table_name <> 'flyway_schema_history'")) {
            rows.next();
            assertEquals(5, rows.getInt(1));
        }
        Flyway.configure().dataSource(URL, USER, PASSWORD).schemas(SCHEMA).load().validate();
    }

    @Test
    void enforcesRelationshipsAndUniqueness() throws SQLException {
        execute("INSERT INTO users (full_name,email,phone_e164,password_hash,role) VALUES ('Test Worker','worker@example.test','+919876543210','01234567890123456789','WORKER')");
        execute("INSERT INTO worker_profiles (user_id,city,area) SELECT id,'Pune','Central' FROM users WHERE email='worker@example.test'");
        execute("INSERT INTO service_categories (name,slug) VALUES ('Agriculture','agriculture')");
        execute("INSERT INTO skills (category_id,name) SELECT id,'Harvesting' FROM service_categories WHERE slug='agriculture'");
        execute("INSERT INTO worker_skills (worker_id,skill_id) SELECT worker_profiles.id,skills.id FROM worker_profiles CROSS JOIN skills");
        rejects("INSERT INTO users (full_name,email,phone_e164,password_hash,role) VALUES ('Other','WORKER@example.test','+919876543211','01234567890123456789','CUSTOMER')", "23505");
        rejects("INSERT INTO worker_profiles (user_id,city,area) SELECT id,'Pune','Central' FROM users WHERE email='worker@example.test'", "23505");
        rejects("INSERT INTO service_categories (name,slug) VALUES ('AGRICULTURE','other')", "23505");
        rejects("INSERT INTO skills (category_id,name) SELECT id,'HARVESTING' FROM service_categories WHERE slug='agriculture'", "23505");
        rejects("INSERT INTO worker_skills SELECT worker_id,skill_id,now() FROM worker_skills", "23505");
        rejects("INSERT INTO worker_skills (worker_id,skill_id) VALUES (999999,999999)", "23503");
        rejects("INSERT INTO skills (category_id,name) VALUES (999999,'Planting')", "23503");
        rejects("DELETE FROM users WHERE email='worker@example.test'", "23503");
    }

    @Test
    void rejectsInvalidValuesAndNullablePairs() {
        rejects("INSERT INTO users (full_name,email,phone_e164,password_hash,role) VALUES ('A','bad@example.test','123','short','OTHER')", "23514");
        rejects("INSERT INTO service_categories (name,slug) VALUES ('Valid','Invalid Slug')", "23514");
        rejects("INSERT INTO worker_profiles (user_id,city,area,rate_amount) VALUES (999999,'Pune','Area',100)", "23514");
        rejects("INSERT INTO worker_profiles (user_id,city,area,latitude) VALUES (999999,'Pune','Area',10)", "23514");
        rejects("INSERT INTO worker_profiles (user_id,city,area,latitude,longitude) VALUES (999999,'Pune','Area','NaN',10)", "23514");
        rejects("INSERT INTO worker_profiles (user_id,city,area,service_radius_km) VALUES (999999,'Pune','Area','NaN')", "23514");
        rejects("INSERT INTO service_categories (name,slug,created_at) VALUES ('Valid','valid','infinity')", "23514");
    }
}
