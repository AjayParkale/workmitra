package com.workmitra.worker.repository;

import static com.workmitra.worker.repository.CatalogRepository.SKILL_COLUMNS;
import static com.workmitra.worker.repository.CatalogRepository.SKILL_ORDER;

import com.workmitra.worker.dto.WorkerRequests.DiscoveryQuery;
import com.workmitra.worker.dto.WorkerRequests.ProfileUpdate;
import com.workmitra.worker.dto.WorkerResponses.OwnerProfile;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.dto.WorkerResponses.PublicWorker;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

@Repository
public class WorkerRepository {
    private static final String PROFILE_COLUMNS = """
            p.id AS worker_id, u.full_name, p.bio, p.experience_years, p.rate_amount, p.rate_unit,
            p.currency_code, p.city, p.area, p.verification_status
            """;
    private static final String PROFILES = " FROM worker_profiles p JOIN users u ON u.id = p.user_id ";
    private static final String ELIGIBLE = PROFILES + """
            WHERE u.role = 'WORKER' AND u.account_status = 'ACTIVE' AND p.verification_status <> 'REJECTED'
            """;
    private static final String ASSIGNED_CATALOG =
            " JOIN skills s ON s.id = ws.skill_id JOIN service_categories c ON c.id = s.category_id";
    private static final String ASSIGNMENTS = "worker_skills ws" + ASSIGNED_CATALOG;
    private static final String ACTIVE_ASSIGNMENT = " WHERE ws.worker_id = p.id AND s.is_active AND c.is_active";
    private static final String WORKER_ORDER = " ORDER BY lower(u.full_name), p.id";
    private static final String SEARCH_TEXT = """
             AND (strpos(lower(u.full_name), lower(:q)) > 0
               OR strpos(lower(s.name), lower(:q)) > 0
               OR strpos(lower(c.name), lower(:q)) > 0)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public WorkerRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page<PublicWorker> discover(DiscoveryQuery query) {
        var parameters = new MapSqlParameterSource();
        var eligible = new StringBuilder(ELIGIBLE);
        if (query.verifiedOnly()) {
            eligible.append(" AND p.verification_status = 'VERIFIED'");
        }
        appendFilter(eligible, parameters, " AND lower(p.city) = lower(:city)", "city", query.city());
        appendFilter(eligible, parameters, " AND lower(p.area) = lower(:area)", "area", query.area());

        eligible.append(" AND EXISTS (SELECT 1 FROM ").append(ASSIGNMENTS).append(ACTIVE_ASSIGNMENT);
        appendFilter(eligible, parameters, " AND c.id = :categoryId", "categoryId", query.categoryId());
        appendFilter(eligible, parameters, " AND s.id = :skillId", "skillId", query.skillId());
        appendFilter(eligible, parameters, SEARCH_TEXT, "q", query.q());
        eligible.append(")");

        long total = jdbc.queryForObject("SELECT count(*)" + eligible, parameters, Long.class);
        var paging = query.paging();
        parameters.addValue("limit", paging.pageSize()).addValue("offset", paging.offset());
        return paging.result(publicWorkers(eligible + WORKER_ORDER + " LIMIT :limit OFFSET :offset", parameters), total);
    }

    public Optional<PublicWorker> detail(long workerId) {
        String eligible = ELIGIBLE + " AND p.id = :workerId AND EXISTS (SELECT 1 FROM "
                + ASSIGNMENTS + ACTIVE_ASSIGNMENT + ")";
        return publicWorkers(eligible, new MapSqlParameterSource("workerId", workerId)).stream().findFirst();
    }

    private List<PublicWorker> publicWorkers(String selection, MapSqlParameterSource parameters) {
        // Select the worker page before expanding its skill arrays.
        return jdbc.query("WITH selected AS (SELECT " + PROFILE_COLUMNS + selection + ") "
                + "SELECT p.*, " + SKILL_COLUMNS + " FROM selected p JOIN worker_skills ws ON ws.worker_id = p.worker_id"
                + ASSIGNED_CATALOG + " WHERE s.is_active AND c.is_active"
                + " ORDER BY lower(p.full_name), p.worker_id, " + SKILL_ORDER, parameters, rows -> {
                    Map<Long, PublicWorker> workers = new LinkedHashMap<>();
                    while (rows.next()) {
                        long id = rows.getLong("worker_id");
                        PublicWorker worker = workers.get(id);
                        if (worker == null) {
                            worker = publicWorker(rows, id);
                            workers.put(id, worker);
                        }
                        worker.skills().add(CatalogRepository.skill(rows));
                    }
                    return List.copyOf(workers.values());
                });
    }

    private static PublicWorker publicWorker(ResultSet row, long id) throws SQLException {
        return new PublicWorker(Long.toString(id), row.getString("full_name"), row.getString("bio"),
                row.getInt("experience_years"), row.getBigDecimal("rate_amount"), row.getString("rate_unit"),
                row.getString("currency_code"), row.getString("city"), row.getString("area"),
                row.getString("verification_status"), new ArrayList<>(), null);
    }

    private static void appendFilter(StringBuilder sql, MapSqlParameterSource parameters, String condition,
            String name, Object value) {
        if (value != null) {
            sql.append(condition);
            parameters.addValue(name, value);
        }
    }

    public Optional<Long> profileId(long userId) {
        return jdbc.queryForList("SELECT id FROM worker_profiles WHERE user_id = :userId",
                Map.of("userId", userId), Long.class).stream().findFirst();
    }

    public Optional<Long> lockProfile(long userId) {
        return jdbc.queryForList("SELECT id FROM worker_profiles WHERE user_id = :userId FOR UPDATE",
                Map.of("userId", userId), Long.class).stream().findFirst();
    }

    public Optional<OwnerProfile> ownProfile(long userId) {
        String sql = "SELECT " + PROFILE_COLUMNS + ", p.latitude, p.longitude, p.service_radius_km"
                + ", s.id AS skill_id, (NOT s.is_active OR NOT c.is_active) AS inactive"
                + PROFILES + """
                LEFT JOIN worker_skills ws ON ws.worker_id = p.id
                LEFT JOIN skills s ON s.id = ws.skill_id
                LEFT JOIN service_categories c ON c.id = s.category_id
                WHERE p.user_id = :userId ORDER BY s.id
                """;
        return jdbc.query(sql, Map.of("userId", userId), rows -> {
            if (!rows.next()) {
                return Optional.empty();
            }
            List<String> skillIds = new ArrayList<>();
            List<String> inactiveIds = new ArrayList<>();
            var profile = new OwnerProfile(Long.toString(rows.getLong("worker_id")), Long.toString(userId),
                    rows.getString("full_name"), rows.getString("bio"), rows.getInt("experience_years"),
                    rows.getBigDecimal("rate_amount"), rows.getString("rate_unit"), rows.getString("currency_code"),
                    rows.getString("city"), rows.getString("area"), rows.getBigDecimal("latitude"),
                    rows.getBigDecimal("longitude"), rows.getBigDecimal("service_radius_km"),
                    rows.getString("verification_status"), skillIds, inactiveIds);
            do {
                long skillId = rows.getLong("skill_id");
                if (!rows.wasNull()) {
                    String id = Long.toString(skillId);
                    skillIds.add(id);
                    if (rows.getBoolean("inactive")) {
                        inactiveIds.add(id);
                    }
                }
            } while (rows.next());
            return Optional.of(profile);
        });
    }

    public void updateProfile(long workerId, ProfileUpdate update) {
        var parameters = new MapSqlParameterSource("workerId", workerId)
                .addValue("bio", update.bio()).addValue("experience", update.experienceYears())
                .addValue("rate", update.rateAmount()).addValue("unit", update.rateUnit())
                .addValue("city", update.city()).addValue("area", update.area())
                .addValue("latitude", update.latitude()).addValue("longitude", update.longitude())
                .addValue("radius", update.serviceRadiusKm());
        jdbc.update("""
                UPDATE worker_profiles
                SET bio = :bio, experience_years = :experience, rate_amount = :rate, rate_unit = :unit,
                    city = :city, area = :area, latitude = :latitude, longitude = :longitude,
                    service_radius_km = :radius, updated_at = statement_timestamp()
                WHERE id = :workerId
                """, parameters);

        if (update.skillIds().isEmpty()) {
            jdbc.update("DELETE FROM worker_skills WHERE worker_id = :workerId", parameters);
            return;
        }
        parameters.addValue("skillIds", new SqlArrayValue("int8", update.skillIds().toArray()));
        jdbc.update("DELETE FROM worker_skills WHERE worker_id = :workerId AND NOT (skill_id = ANY (:skillIds))",
                parameters);
        jdbc.update("""
                INSERT INTO worker_skills (worker_id, skill_id)
                SELECT :workerId, s.id FROM skills s
                WHERE s.id = ANY (:skillIds) AND NOT EXISTS (
                    SELECT 1 FROM worker_skills ws WHERE ws.worker_id = :workerId AND ws.skill_id = s.id)
                """, parameters);
    }
}
