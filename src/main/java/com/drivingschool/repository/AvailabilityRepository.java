package com.drivingschool.repository;

import com.drivingschool.model.AvailabilitySlot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Repository for InstructorAvailability table (self-service scheduling slots).
 */
@Repository
public class AvailabilityRepository {

    private final JdbcTemplate jdbcTemplate;

    public AvailabilityRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<AvailabilitySlot> slotRowMapper = (rs, rowNum) -> {
        AvailabilitySlot slot = new AvailabilitySlot();
        slot.setSlotId(rs.getInt("SlotID"));
        slot.setInstructorId(rs.getInt("InstructorID"));
        if (rs.getTimestamp("StartDateTime") != null) {
            slot.setStartDateTime(rs.getTimestamp("StartDateTime").toLocalDateTime());
        }
        if (rs.getTimestamp("EndDateTime") != null) {
            slot.setEndDateTime(rs.getTimestamp("EndDateTime").toLocalDateTime());
        }
        slot.setIsBooked(rs.getBoolean("IsBooked"));

        int sessionId = rs.getInt("SessionID");
        if (!rs.wasNull()) {
            slot.setSessionId(sessionId);
        }
        slot.setNotes(rs.getString("Notes"));

        try {
            slot.setInstructorName(rs.getString("InstructorName"));
        } catch (Exception ignored) {}

        try {
            slot.setTraineeName(rs.getString("TraineeName"));
        } catch (Exception ignored) {}

        try {
            slot.setCarInfo(rs.getString("CarInfo"));
        } catch (Exception ignored) {}

        return slot;
    };

    public Integer save(AvailabilitySlot slot) {
        String sql = """
                INSERT INTO InstructorAvailability (InstructorID, StartDateTime, EndDateTime, IsBooked, SessionID, Notes)
                VALUES (?, ?, ?, ?, ?, ?)
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, slot.getInstructorId());
            ps.setTimestamp(2, Timestamp.valueOf(slot.getStartDateTime()));
            ps.setTimestamp(3, Timestamp.valueOf(slot.getEndDateTime()));
            ps.setBoolean(4, slot.getIsBooked() != null && slot.getIsBooked());
            if (slot.getSessionId() != null) {
                ps.setInt(5, slot.getSessionId());
            } else {
                ps.setNull(5, java.sql.Types.INTEGER);
            }
            ps.setString(6, slot.getNotes());
            return ps;
        }, keyHolder);

        Map<String, Object> keys = keyHolder.getKeys();
        if (keys != null) {
            for (Map.Entry<String, Object> entry : keys.entrySet()) {
                if ("SLOTID".equalsIgnoreCase(entry.getKey())) {
                    return ((Number) entry.getValue()).intValue();
                }
            }
        }
        throw new IllegalStateException("Failed to retrieve generated SlotID");
    }

    public AvailabilitySlot findById(Integer slotId) {
        String sql = """
                SELECT a.*,
                       CONCAT(i.FirstName, ' ', i.LastName) AS InstructorName,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       CASE WHEN c.CarID IS NOT NULL THEN CONCAT(c.Brand, ' ', c.Model, ' (', c.TransmissionType, ')') ELSE NULL END AS CarInfo
                FROM InstructorAvailability a
                JOIN Instructor i ON a.InstructorID = i.InstructorID
                LEFT JOIN Session s ON a.SessionID = s.SessionID
                LEFT JOIN Trainee t ON s.TraineeID = t.TraineeID
                LEFT JOIN Car c ON c.AssignedInstructorID = i.InstructorID
                WHERE a.SlotID = ?
                """;
        List<AvailabilitySlot> slots = jdbcTemplate.query(sql, slotRowMapper, slotId);
        return slots.isEmpty() ? null : slots.getFirst();
    }

    public List<AvailabilitySlot> findByInstructorId(Integer instructorId) {
        String sql = """
                SELECT a.*,
                       CONCAT(i.FirstName, ' ', i.LastName) AS InstructorName,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       CASE WHEN c.CarID IS NOT NULL THEN CONCAT(c.Brand, ' ', c.Model, ' (', c.TransmissionType, ')') ELSE NULL END AS CarInfo
                FROM InstructorAvailability a
                JOIN Instructor i ON a.InstructorID = i.InstructorID
                LEFT JOIN Session s ON a.SessionID = s.SessionID
                LEFT JOIN Trainee t ON s.TraineeID = t.TraineeID
                LEFT JOIN Car c ON c.AssignedInstructorID = i.InstructorID
                WHERE a.InstructorID = ? AND a.EndDateTime >= CURRENT_TIMESTAMP
                ORDER BY a.StartDateTime ASC
                """;
        return jdbcTemplate.query(sql, slotRowMapper, instructorId);
    }

    public List<AvailabilitySlot> findUpcomingAvailableByInstructorId(Integer instructorId) {
        String sql = """
                SELECT a.*,
                       CONCAT(i.FirstName, ' ', i.LastName) AS InstructorName,
                       NULL AS TraineeName,
                       CASE WHEN c.CarID IS NOT NULL THEN CONCAT(c.Brand, ' ', c.Model, ' (', c.TransmissionType, ')') ELSE NULL END AS CarInfo
                FROM InstructorAvailability a
                JOIN Instructor i ON a.InstructorID = i.InstructorID
                LEFT JOIN Car c ON c.AssignedInstructorID = i.InstructorID
                WHERE a.InstructorID = ?
                  AND a.IsBooked = FALSE
                  AND a.StartDateTime > CURRENT_TIMESTAMP
                  AND NOT EXISTS (
                      SELECT 1 FROM Session s
                      WHERE s.InstructorID = a.InstructorID
                        AND s.Status != 'Cancelled'
                        AND s.StartDateTime < a.EndDateTime
                        AND s.EndDateTime > a.StartDateTime
                  )
                ORDER BY a.StartDateTime ASC
                """;
        return jdbcTemplate.query(sql, slotRowMapper, instructorId);
    }

    public List<AvailabilitySlot> findAllUpcomingAvailable() {
        String sql = """
                SELECT a.*,
                       CONCAT(i.FirstName, ' ', i.LastName) AS InstructorName,
                       NULL AS TraineeName,
                       CASE WHEN c.CarID IS NOT NULL THEN CONCAT(c.Brand, ' ', c.Model, ' (', c.TransmissionType, ')') ELSE NULL END AS CarInfo
                FROM InstructorAvailability a
                JOIN Instructor i ON a.InstructorID = i.InstructorID
                LEFT JOIN Car c ON c.AssignedInstructorID = i.InstructorID
                WHERE a.IsBooked = FALSE
                  AND a.StartDateTime > CURRENT_TIMESTAMP
                  AND NOT EXISTS (
                      SELECT 1 FROM Session s
                      WHERE s.InstructorID = a.InstructorID
                        AND s.Status != 'Cancelled'
                        AND s.StartDateTime < a.EndDateTime
                        AND s.EndDateTime > a.StartDateTime
                  )
                ORDER BY a.StartDateTime ASC
                """;
        return jdbcTemplate.query(sql, slotRowMapper);
    }

    public boolean hasOverlappingSlot(Integer instructorId, LocalDateTime start, LocalDateTime end) {
        String sql = """
                SELECT COUNT(*) FROM InstructorAvailability
                WHERE InstructorID = ?
                  AND StartDateTime < ?
                  AND EndDateTime > ?
                """;
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class,
                instructorId, Timestamp.valueOf(end), Timestamp.valueOf(start));
        return count != null && count > 0;
    }

    public int markAsBooked(Integer slotId, Integer sessionId) {
        String sql = """
                UPDATE InstructorAvailability
                SET IsBooked = TRUE, SessionID = ?
                WHERE SlotID = ? AND IsBooked = FALSE
                """;
        return jdbcTemplate.update(sql, sessionId, slotId);
    }

    public int markOverlappingSlotsAsBooked(Integer instructorId, LocalDateTime start, LocalDateTime end, Integer sessionId) {
        String sql = """
                UPDATE InstructorAvailability
                SET IsBooked = TRUE, SessionID = ?
                WHERE InstructorID = ?
                  AND IsBooked = FALSE
                  AND StartDateTime < ?
                  AND EndDateTime > ?
                """;
        return jdbcTemplate.update(sql, sessionId, instructorId, Timestamp.valueOf(end), Timestamp.valueOf(start));
    }

    public void releaseSlotBySessionId(Integer sessionId) {
        String sql = """
                UPDATE InstructorAvailability
                SET IsBooked = FALSE, SessionID = NULL
                WHERE SessionID = ?
                """;
        jdbcTemplate.update(sql, sessionId);
    }

    public void delete(Integer slotId) {
        jdbcTemplate.update("DELETE FROM InstructorAvailability WHERE SlotID = ?", slotId);
    }

    public Integer countUpcomingAvailableByInstructorId(Integer instructorId) {
        String sql = """
                SELECT COUNT(*) FROM InstructorAvailability a
                WHERE a.InstructorID = ?
                  AND a.IsBooked = FALSE
                  AND a.StartDateTime > CURRENT_TIMESTAMP
                  AND NOT EXISTS (
                      SELECT 1 FROM Session s
                      WHERE s.InstructorID = a.InstructorID
                        AND s.Status != 'Cancelled'
                        AND s.StartDateTime < a.EndDateTime
                        AND s.EndDateTime > a.StartDateTime
                  )
                """;
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, instructorId);
        return count != null ? count : 0;
    }
}
