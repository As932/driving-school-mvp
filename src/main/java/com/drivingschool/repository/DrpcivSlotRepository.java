package com.drivingschool.repository;

import com.drivingschool.model.DrpcivExamSlot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Repository for synced Bucharest DRPCIV exam slots.
 */
@Repository
public class DrpcivSlotRepository {

    private final JdbcTemplate jdbcTemplate;

    public DrpcivSlotRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<DrpcivExamSlot> slotRowMapper = (rs, rowNum) -> {
        DrpcivExamSlot slot = new DrpcivExamSlot();
        slot.setDrpcivSlotId(rs.getInt("DrpcivSlotID"));
        slot.setExternalSlotCode(rs.getString("ExternalSlotCode"));
        slot.setExamType(rs.getString("ExamType"));
        slot.setExamCenter(rs.getString("ExamCenter"));
        if (rs.getDate("ExamDate") != null) {
            slot.setExamDate(rs.getDate("ExamDate").toLocalDate());
        }
        slot.setSlotTime(rs.getString("SlotTime"));
        slot.setTotalSeats(rs.getInt("TotalSeats"));
        slot.setAvailableSeats(rs.getInt("AvailableSeats"));
        if (rs.getTimestamp("LastSyncedAt") != null) {
            slot.setLastSyncedAt(rs.getTimestamp("LastSyncedAt").toLocalDateTime());
        }
        return slot;
    };

    public List<DrpcivExamSlot> findUpcomingSlots() {
        String sql = """
                SELECT * FROM DrpcivExamSlot
                WHERE ExamDate >= CURRENT_DATE
                ORDER BY ExamDate ASC, SlotTime ASC
                """;
        return jdbcTemplate.query(sql, slotRowMapper);
    }

    public List<DrpcivExamSlot> findUpcomingByType(String examType) {
        String sql = """
                SELECT * FROM DrpcivExamSlot
                WHERE ExamDate >= CURRENT_DATE AND ExamType = ?
                ORDER BY ExamDate ASC, SlotTime ASC
                """;
        return jdbcTemplate.query(sql, slotRowMapper, examType);
    }

    public DrpcivExamSlot findById(Integer slotId) {
        List<DrpcivExamSlot> list = jdbcTemplate.query(
                "SELECT * FROM DrpcivExamSlot WHERE DrpcivSlotID = ?", slotRowMapper, slotId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public void upsertSlot(DrpcivExamSlot slot) {
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM DrpcivExamSlot WHERE ExternalSlotCode = ?",
                Integer.class, slot.getExternalSlotCode());

        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        if (exists != null && exists > 0) {
            jdbcTemplate.update("""
                    UPDATE DrpcivExamSlot
                    SET ExamCenter = ?, ExamDate = ?, SlotTime = ?, TotalSeats = ?, LastSyncedAt = ?
                    WHERE ExternalSlotCode = ?
                    """,
                    slot.getExamCenter(),
                    Date.valueOf(slot.getExamDate()),
                    slot.getSlotTime(),
                    slot.getTotalSeats(),
                    now,
                    slot.getExternalSlotCode());
        } else {
            jdbcTemplate.update("""
                    INSERT INTO DrpcivExamSlot (
                        ExternalSlotCode, ExamType, ExamCenter, ExamDate, SlotTime,
                        TotalSeats, AvailableSeats, LastSyncedAt
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    slot.getExternalSlotCode(),
                    slot.getExamType(),
                    slot.getExamCenter(),
                    Date.valueOf(slot.getExamDate()),
                    slot.getSlotTime(),
                    slot.getTotalSeats(),
                    slot.getAvailableSeats(),
                    now);
        }
    }

    public int decrementSeat(Integer slotId) {
        return jdbcTemplate.update("""
                UPDATE DrpcivExamSlot
                SET AvailableSeats = AvailableSeats - 1, LastSyncedAt = CURRENT_TIMESTAMP
                WHERE DrpcivSlotID = ? AND AvailableSeats > 0
                """, slotId);
    }

    public void incrementSeatMatching(String examType, String examCenter, LocalDate examDate, String slotTime) {
        if (examType == null || examCenter == null || examDate == null || slotTime == null) {
            return;
        }
        jdbcTemplate.update("""
                UPDATE DrpcivExamSlot
                SET AvailableSeats = LEAST(TotalSeats, AvailableSeats + 1), LastSyncedAt = CURRENT_TIMESTAMP
                WHERE ExamType = ? AND ExamCenter = ? AND ExamDate = ? AND SlotTime = ?
                """, examType, examCenter, Date.valueOf(examDate), slotTime);
    }
}
