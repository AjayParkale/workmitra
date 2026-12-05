package com.workmitra;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;
import org.postgresql.Driver;
import org.postgresql.PGProperty;

/** Validates the test target before Flyway or any schema writes run. */
record TestDatabase(String url, String username, String password, String schema) {
    static TestDatabase fromEnvironment() throws SQLException {
        String url = System.getenv("TEST_DB_URL");
        String username = System.getenv("TEST_DB_USERNAME");
        String password = System.getenv("TEST_DB_PASSWORD");
        if (url == null || username == null || password == null) {
            throw new IllegalStateException("Set TEST_DB_URL, TEST_DB_USERNAME and TEST_DB_PASSWORD to run PostgreSQL integration tests");
        }
        validateUrl(url);

        var database = new TestDatabase(url, username, password, "test_" + UUID.randomUUID().toString().replace("-", ""));
        try (var connection = database.connect();
                var statement = connection.prepareStatement("SELECT current_database()");
                var rows = statement.executeQuery()) {
            rows.next();
            rejectApplicationDatabase(rows.getString(1));
        }
        return database;
    }

    static void validateUrl(String url) {
        Properties properties = Driver.parseURL(url, new Properties());
        if (properties == null || !properties.containsKey(PGProperty.PG_DBNAME.getName())) {
            throw new IllegalStateException("TEST_DB_URL must name a PostgreSQL test database");
        }
        rejectApplicationDatabase(PGProperty.PG_DBNAME.get(properties));
    }

    private static void rejectApplicationDatabase(String name) {
        if ("workmitra_db".equalsIgnoreCase(name)) {
            throw new IllegalStateException("Integration tests must never use workmitra_db");
        }
    }

    Connection connect() throws SQLException {
        return DriverManager.getConnection(url, username, password);
    }

    void dropSchema() throws SQLException {
        // The identifier is generated internally from a UUID. JDBC cannot bind identifiers.
        try (var connection = connect(); var statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
