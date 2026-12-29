package com.drivingschool.repository;

import com.drivingschool.model.PracticeRoute;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

/**
 * Repository for saved Bucharest PracticeRoute records.
 */
@Repository
public class PracticeRouteRepository {

    private final JdbcTemplate jdbcTemplate;

    public PracticeRouteRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<PracticeRoute> routeRowMapper = (rs, rowNum) -> {
        PracticeRoute route = new PracticeRoute();
        route.setRouteId(rs.getInt("RouteID"));
        route.setRouteName(rs.getString("RouteName"));
        route.setCity(rs.getString("City"));
        route.setStartZone(rs.getString("StartZone"));
        route.setDifficulty(rs.getString("Difficulty"));
        route.setEstimatedMinutes(rs.getInt("EstimatedMinutes"));
        route.setDistanceKm(rs.getBigDecimal("DistanceKm"));
        route.setFocusSkills(rs.getString("FocusSkills"));
        route.setCheckpointsJson(rs.getString("CheckpointsJson"));
        route.setTips(rs.getString("Tips"));
        route.setCreatedByRole(rs.getString("CreatedByRole"));

        int createdBy = rs.getInt("CreatedByUserID");
        if (!rs.wasNull()) {
            route.setCreatedByUserId(createdBy);
        }
        route.setIsRecommended(rs.getBoolean("IsRecommended"));
        if (rs.getTimestamp("CreatedAt") != null) {
            route.setCreatedAt(rs.getTimestamp("CreatedAt").toLocalDateTime());
        }
        return route;
    };

    public Integer save(PracticeRoute route) {
        String sql = """
                INSERT INTO PracticeRoute (
                    RouteName, City, StartZone, Difficulty, EstimatedMinutes,
                    DistanceKm, FocusSkills, CheckpointsJson, Tips,
                    CreatedByRole, CreatedByUserID, IsRecommended
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, route.getRouteName());
            ps.setString(2, route.getCity() != null ? route.getCity() : "Bucharest");
            ps.setString(3, route.getStartZone());
            ps.setString(4, route.getDifficulty());
            ps.setInt(5, route.getEstimatedMinutes());
            ps.setBigDecimal(6, route.getDistanceKm());
            ps.setString(7, route.getFocusSkills());
            ps.setString(8, route.getCheckpointsJson());
            ps.setString(9, route.getTips());
            ps.setString(10, route.getCreatedByRole());
            if (route.getCreatedByUserId() != null) {
                ps.setInt(11, route.getCreatedByUserId());
            } else {
                ps.setNull(11, java.sql.Types.INTEGER);
            }
            ps.setBoolean(12, Boolean.TRUE.equals(route.getIsRecommended()));
            return ps;
        }, keyHolder);

        Map<String, Object> keys = keyHolder.getKeys();
        if (keys != null) {
            for (Map.Entry<String, Object> e : keys.entrySet()) {
                if ("ROUTEID".equalsIgnoreCase(e.getKey())) {
                    return ((Number) e.getValue()).intValue();
                }
            }
        }
        throw new IllegalStateException("Failed to retrieve generated RouteID");
    }

    public PracticeRoute findById(Integer routeId) {
        List<PracticeRoute> list = jdbcTemplate.query(
                "SELECT * FROM PracticeRoute WHERE RouteID = ?", routeRowMapper, routeId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public List<PracticeRoute> findVisibleForUser(Integer userId) {
        String sql = """
                SELECT * FROM PracticeRoute
                WHERE IsRecommended = TRUE OR CreatedByUserID = ?
                ORDER BY IsRecommended DESC, CreatedAt DESC, RouteID DESC
                """;
        return jdbcTemplate.query(sql, routeRowMapper, userId);
    }

    public List<PracticeRoute> findAll() {
        return jdbcTemplate.query(
                "SELECT * FROM PracticeRoute ORDER BY IsRecommended DESC, CreatedAt DESC, RouteID DESC",
                routeRowMapper);
    }

    public void delete(Integer routeId) {
        jdbcTemplate.update("DELETE FROM PracticeRoute WHERE RouteID = ?", routeId);
    }
}
