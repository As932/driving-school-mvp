package com.drivingschool.repository;

import com.drivingschool.model.InstructorChangeRequest;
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
 * Repository for admin-approved InstructorChangeRequest records.
 */
@Repository
public class InstructorChangeRequestRepository {

    private final JdbcTemplate jdbcTemplate;

    public InstructorChangeRequestRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<InstructorChangeRequest> rowMapper = (rs, rowNum) -> {
        InstructorChangeRequest r = new InstructorChangeRequest();
        r.setRequestId(rs.getInt("RequestID"));
        r.setTraineeId(rs.getInt("TraineeID"));
        r.setCurrentInstructorId(rs.getInt("CurrentInstructorID"));
        r.setRequestedInstructorId(rs.getInt("RequestedInstructorID"));
        r.setReason(rs.getString("Reason"));
        r.setStatus(rs.getString("Status"));
        if (rs.getTimestamp("CreatedAt") != null) {
            r.setCreatedAt(rs.getTimestamp("CreatedAt").toLocalDateTime());
        }
        try {
            r.setTraineeName(rs.getString("TraineeName"));
            r.setCurrentInstructorName(rs.getString("CurrentInstructorName"));
            r.setRequestedInstructorName(rs.getString("RequestedInstructorName"));
        } catch (Exception ignored) {}
        return r;
    };

    public Integer save(InstructorChangeRequest request) {
        String sql = """
                INSERT INTO InstructorChangeRequest (
                    TraineeID, CurrentInstructorID, RequestedInstructorID, Reason, Status
                ) VALUES (?, ?, ?, ?, 'PENDING')
                """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, request.getTraineeId());
            ps.setInt(2, request.getCurrentInstructorId());
            ps.setInt(3, request.getRequestedInstructorId());
            ps.setString(4, request.getReason());
            return ps;
        }, keyHolder);

        Map<String, Object> keys = keyHolder.getKeys();
        if (keys != null) {
            for (Map.Entry<String, Object> e : keys.entrySet()) {
                if ("REQUESTID".equalsIgnoreCase(e.getKey())) {
                    return ((Number) e.getValue()).intValue();
                }
            }
        }
        throw new IllegalStateException("Failed to retrieve generated RequestID");
    }

    public InstructorChangeRequest findById(Integer requestId) {
        String sql = """
                SELECT r.*,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       CONCAT(ci.FirstName, ' ', ci.LastName) AS CurrentInstructorName,
                       CONCAT(ri.FirstName, ' ', ri.LastName) AS RequestedInstructorName
                FROM InstructorChangeRequest r
                JOIN Trainee t ON r.TraineeID = t.TraineeID
                JOIN Instructor ci ON r.CurrentInstructorID = ci.InstructorID
                JOIN Instructor ri ON r.RequestedInstructorID = ri.InstructorID
                WHERE r.RequestID = ?
                """;
        List<InstructorChangeRequest> list = jdbcTemplate.query(sql, rowMapper, requestId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public List<InstructorChangeRequest> findPendingRequests() {
        String sql = """
                SELECT r.*,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       CONCAT(ci.FirstName, ' ', ci.LastName) AS CurrentInstructorName,
                       CONCAT(ri.FirstName, ' ', ri.LastName) AS RequestedInstructorName
                FROM InstructorChangeRequest r
                JOIN Trainee t ON r.TraineeID = t.TraineeID
                JOIN Instructor ci ON r.CurrentInstructorID = ci.InstructorID
                JOIN Instructor ri ON r.RequestedInstructorID = ri.InstructorID
                WHERE r.Status = 'PENDING'
                ORDER BY r.CreatedAt DESC
                """;
        return jdbcTemplate.query(sql, rowMapper);
    }

    public InstructorChangeRequest findPendingByTraineeId(Integer traineeId) {
        String sql = """
                SELECT r.*,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       CONCAT(ci.FirstName, ' ', ci.LastName) AS CurrentInstructorName,
                       CONCAT(ri.FirstName, ' ', ri.LastName) AS RequestedInstructorName
                FROM InstructorChangeRequest r
                JOIN Trainee t ON r.TraineeID = t.TraineeID
                JOIN Instructor ci ON r.CurrentInstructorID = ci.InstructorID
                JOIN Instructor ri ON r.RequestedInstructorID = ri.InstructorID
                WHERE r.TraineeID = ? AND r.Status = 'PENDING'
                ORDER BY r.CreatedAt DESC
                LIMIT 1
                """;
        List<InstructorChangeRequest> list = jdbcTemplate.query(sql, rowMapper, traineeId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public void updateStatus(Integer requestId, String status) {
        jdbcTemplate.update("UPDATE InstructorChangeRequest SET Status = ? WHERE RequestID = ?", status, requestId);
    }

    public int countPending() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM InstructorChangeRequest WHERE Status = 'PENDING'", Integer.class);
        return count != null ? count : 0;
    }
}
