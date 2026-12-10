package com.workmitra.auth.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {
    public enum Role { CUSTOMER, WORKER, ADMIN }
    public enum Status { ACTIVE, SUSPENDED, DEACTIVATED }

    public record Identity(long id, Role role, Status status) {}
    public record Credentials(Identity identity, String passwordHash) {}
    public record Profile(String city, String area, String verificationStatus) {}
    public record Account(Identity identity, String fullName, String email, String phone, Profile profile) {}

    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Identity createUser(String fullName, String email, String phone, String passwordHash, Role role) {
        return jdbc.queryForObject("""
                INSERT INTO users (full_name, email, phone_e164, password_hash, role, updated_at)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                RETURNING id, role, account_status
                """, (row, index) -> identity(row), fullName, email, phone, passwordHash, role.name());
    }

    public void createWorkerProfile(long userId, String city, String area) {
        jdbc.update("""
                INSERT INTO worker_profiles (user_id, city, area, verification_status, updated_at)
                VALUES (?, ?, ?, 'UNVERIFIED', CURRENT_TIMESTAMP)
                """, userId, city, area);
    }

    public Optional<Credentials> findCredentials(String email) {
        return jdbc.query("""
                SELECT id, role, account_status, password_hash
                FROM users WHERE lower(email) = ?
                """, (row, index) -> new Credentials(identity(row), row.getString("password_hash")), email)
                .stream().findFirst();
    }

    public Optional<Identity> findIdentity(long userId) {
        return jdbc.query("SELECT id, role, account_status FROM users WHERE id = ?",
                (row, index) -> identity(row), userId).stream().findFirst();
    }

    public Optional<Identity> lockIdentity(long userId) {
        return jdbc.query("SELECT id, role, account_status FROM users WHERE id = ? FOR UPDATE",
                (row, index) -> identity(row), userId).stream().findFirst();
    }

    public Optional<Account> findAccount(long userId) {
        return jdbc.query("""
                SELECT u.id, u.role, u.account_status, u.full_name, u.email, u.phone_e164,
                       p.city, p.area, p.verification_status
                FROM users u
                LEFT JOIN worker_profiles p ON p.user_id = u.id AND u.role = 'WORKER'
                WHERE u.id = ?
                """, (row, index) -> {
                    String verification = row.getString("verification_status");
                    Profile profile = verification == null ? null
                            : new Profile(row.getString("city"), row.getString("area"), verification);
                    return new Account(identity(row), row.getString("full_name"), row.getString("email"),
                            row.getString("phone_e164"), profile);
                }, userId).stream().findFirst();
    }

    private static Identity identity(ResultSet row) throws SQLException {
        return new Identity(row.getLong("id"), Role.valueOf(row.getString("role")),
                Status.valueOf(row.getString("account_status")));
    }
}
