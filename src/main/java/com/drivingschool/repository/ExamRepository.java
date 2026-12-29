package com.drivingschool.repository;

import com.drivingschool.model.Exam;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

/**
 * Exam Repository - Data Access Layer using raw SQL (includes DRPCIV sync metadata)
 */
@Repository
public class ExamRepository {
    private final JdbcTemplate jdbcTemplate;

    public ExamRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<Exam> examRowMapper = (rs, rowNum) -> {
        Exam exam = new Exam();
        exam.setExamId(rs.getInt("ExamID"));
        exam.setExamType(rs.getString("ExamType"));
        exam.setScheduledDate(rs.getDate("ScheduledDate").toLocalDate());
        exam.setStatus(rs.getString("Status"));
        exam.setTraineeId(rs.getInt("TraineeID"));

        try {
            exam.setDrpcivConfirmationCode(rs.getString("DrpcivConfirmationCode"));
            exam.setExamCenter(rs.getString("ExamCenter"));
            exam.setSlotTime(rs.getString("SlotTime"));
            exam.setDrpcivSyncStatus(rs.getString("DrpcivSyncStatus"));
            if (rs.getTimestamp("LastSyncedAt") != null) {
                exam.setLastSyncedAt(rs.getTimestamp("LastSyncedAt").toLocalDateTime());
            }
        } catch (Exception ignored) {}

        try {
            exam.setTraineeName(rs.getString("TraineeName"));
        } catch (Exception ignored) {}

        return exam;
    };

    public List<Exam> findAll() {
        String sql = """
            SELECT
                e.ExamID, e.ExamType, e.ScheduledDate, e.Status, e.TraineeID,
                e.DrpcivConfirmationCode, e.ExamCenter, e.SlotTime, e.DrpcivSyncStatus, e.LastSyncedAt,
                CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName
            FROM Exam e
            LEFT JOIN Trainee t ON e.TraineeID = t.TraineeID
            ORDER BY e.ScheduledDate DESC
            """;

        return jdbcTemplate.query(sql, examRowMapper);
    }

    public Exam findById(Integer examId) {
        String sql = """
            SELECT
                e.ExamID, e.ExamType, e.ScheduledDate, e.Status, e.TraineeID,
                e.DrpcivConfirmationCode, e.ExamCenter, e.SlotTime, e.DrpcivSyncStatus, e.LastSyncedAt,
                CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName
            FROM Exam e
            LEFT JOIN Trainee t ON e.TraineeID = t.TraineeID
            WHERE e.ExamID = ?
            """;

        List<Exam> exams = jdbcTemplate.query(sql, examRowMapper, examId);
        return exams.isEmpty() ? null : exams.getFirst();
    }

    public List<Exam> findByTraineeId(Integer traineeId) {
        String sql = """
            SELECT
                e.ExamID, e.ExamType, e.ScheduledDate, e.Status, e.TraineeID,
                e.DrpcivConfirmationCode, e.ExamCenter, e.SlotTime, e.DrpcivSyncStatus, e.LastSyncedAt
            FROM Exam e
            WHERE e.TraineeID = ?
            ORDER BY e.ScheduledDate DESC
            """;

        return jdbcTemplate.query(sql, examRowMapper, traineeId);
    }

    public List<Exam> findByExamType(String examType) {
        String sql = """
            SELECT
                e.ExamID, e.ExamType, e.ScheduledDate, e.Status, e.TraineeID,
                e.DrpcivConfirmationCode, e.ExamCenter, e.SlotTime, e.DrpcivSyncStatus, e.LastSyncedAt,
                CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName
            FROM Exam e
            LEFT JOIN Trainee t ON e.TraineeID = t.TraineeID
            WHERE e.ExamType = ?
            ORDER BY e.ScheduledDate DESC
            """;

        return jdbcTemplate.query(sql, examRowMapper, examType);
    }

    public List<Exam> findByStatus(String status) {
        String sql = """
            SELECT
                e.ExamID, e.ExamType, e.ScheduledDate, e.Status, e.TraineeID,
                e.DrpcivConfirmationCode, e.ExamCenter, e.SlotTime, e.DrpcivSyncStatus, e.LastSyncedAt,
                CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName
            FROM Exam e
            LEFT JOIN Trainee t ON e.TraineeID = t.TraineeID
            WHERE e.Status = ?
            ORDER BY e.ScheduledDate DESC
            """;

        return jdbcTemplate.query(sql, examRowMapper, status);
    }

    public Integer save(Exam exam) {
        String sql = """
            INSERT INTO Exam (
                ExamType, ScheduledDate, Status, TraineeID,
                DrpcivConfirmationCode, ExamCenter, SlotTime, DrpcivSyncStatus, LastSyncedAt
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, exam.getExamType());
            ps.setDate(2, java.sql.Date.valueOf(exam.getScheduledDate()));
            ps.setString(3, exam.getStatus());
            ps.setInt(4, exam.getTraineeId());
            ps.setString(5, exam.getDrpcivConfirmationCode());
            ps.setString(6, exam.getExamCenter());
            ps.setString(7, exam.getSlotTime());
            ps.setString(8, exam.getDrpcivSyncStatus() != null ? exam.getDrpcivSyncStatus() : "LOCAL_ONLY");
            if (exam.getLastSyncedAt() != null) {
                ps.setTimestamp(9, Timestamp.valueOf(exam.getLastSyncedAt()));
            } else {
                ps.setNull(9, java.sql.Types.TIMESTAMP);
            }
            return ps;
        }, keyHolder);

        Map<String, Object> keys = keyHolder.getKeys();
        if (keys != null) {
            for (Map.Entry<String, Object> entry : keys.entrySet()) {
                if ("EXAMID".equalsIgnoreCase(entry.getKey())) {
                    return ((Number) entry.getValue()).intValue();
                }
            }
        }

        throw new IllegalStateException("Failed to retrieve generated exam ID");
    }

    public void update(Exam exam) {
        String sql = """
            UPDATE Exam SET
                ExamType = ?,
                ScheduledDate = ?,
                Status = ?,
                TraineeID = ?,
                DrpcivConfirmationCode = COALESCE(?, DrpcivConfirmationCode),
                ExamCenter = COALESCE(?, ExamCenter),
                SlotTime = COALESCE(?, SlotTime),
                DrpcivSyncStatus = COALESCE(?, DrpcivSyncStatus),
                LastSyncedAt = COALESCE(?, LastSyncedAt)
            WHERE ExamID = ?
            """;

        jdbcTemplate.update(sql,
                exam.getExamType(),
                exam.getScheduledDate(),
                exam.getStatus(),
                exam.getTraineeId(),
                exam.getDrpcivConfirmationCode(),
                exam.getExamCenter(),
                exam.getSlotTime(),
                exam.getDrpcivSyncStatus(),
                exam.getLastSyncedAt() != null ? Timestamp.valueOf(exam.getLastSyncedAt()) : null,
                exam.getExamId()
        );
    }

    public void delete(Integer examId) {
        jdbcTemplate.update("DELETE FROM Exam WHERE ExamID = ?", examId);
    }

    public Integer count() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Exam", Integer.class);
    }

    public Integer countByStatus(String status) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Exam WHERE Status = ?", Integer.class, status);
    }

    public Integer countByType(String examType) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Exam WHERE ExamType = ?", Integer.class, examType);
    }

    public Integer countSynced() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM Exam WHERE DrpcivSyncStatus = 'SYNCED'", Integer.class);
        return count != null ? count : 0;
    }
}
