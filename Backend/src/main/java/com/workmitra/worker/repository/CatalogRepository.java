package com.workmitra.worker.repository;

import com.workmitra.worker.dto.WorkerRequests.CatalogQuery;
import com.workmitra.worker.dto.WorkerResponses.Category;
import com.workmitra.worker.dto.WorkerResponses.Page;
import com.workmitra.worker.dto.WorkerResponses.Skill;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

@Repository
public class CatalogRepository {
    static final String SKILL_COLUMNS = """
            s.id AS skill_id, s.name AS skill_name, c.id AS category_id, c.name AS category_name, c.slug
            """;
    static final String SKILL_ORDER = "lower(c.name), c.id, lower(s.name), s.id";
    static final String CATALOG_JOIN = "skills s JOIN service_categories c ON c.id = s.category_id";

    public record LockedCategory(long id, boolean active) {}
    public record LockedSkill(long categoryId, boolean active) {}

    private final NamedParameterJdbcTemplate jdbc;

    public CatalogRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page<Skill> catalog(CatalogQuery query) {
        var parameters = new MapSqlParameterSource();
        String from = " FROM " + CATALOG_JOIN + " WHERE s.is_active AND c.is_active";
        if (query.categoryId() != null) {
            from += " AND c.id = :categoryId";
            parameters.addValue("categoryId", query.categoryId());
        }
        long total = jdbc.queryForObject("SELECT count(*)" + from, parameters, Long.class);
        var paging = query.paging();
        parameters.addValue("limit", paging.pageSize()).addValue("offset", paging.offset());
        List<Skill> items = jdbc.query("SELECT " + SKILL_COLUMNS + from + " ORDER BY " + SKILL_ORDER
                + " LIMIT :limit OFFSET :offset", parameters, (row, index) -> skill(row));
        return paging.result(items, total);
    }

    public List<LockedCategory> lockCategories(Set<Long> skillIds) {
        return jdbc.query("""
                SELECT id, is_active FROM service_categories
                WHERE id IN (SELECT category_id FROM skills WHERE id = ANY (:skillIds))
                ORDER BY id FOR SHARE
                """, Map.of("skillIds", new SqlArrayValue("int8", skillIds.toArray())),
                (row, index) -> new LockedCategory(row.getLong("id"), row.getBoolean("is_active")));
    }

    public List<LockedSkill> lockSkills(Set<Long> skillIds) {
        return jdbc.query("""
                SELECT category_id, is_active FROM skills WHERE id = ANY (:skillIds)
                ORDER BY id FOR SHARE
                """, Map.of("skillIds", new SqlArrayValue("int8", skillIds.toArray())),
                (row, index) -> new LockedSkill(row.getLong("category_id"), row.getBoolean("is_active")));
    }

    static Skill skill(ResultSet row) throws SQLException {
        return new Skill(Long.toString(row.getLong("skill_id")), row.getString("skill_name"),
                new Category(Long.toString(row.getLong("category_id")), row.getString("category_name"),
                        row.getString("slug")));
    }
}
