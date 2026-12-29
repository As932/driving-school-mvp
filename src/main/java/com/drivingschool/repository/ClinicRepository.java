package com.drivingschool.repository;

import com.drivingschool.model.ClinicAppointment;
import com.drivingschool.model.PartnerClinic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

/**
 * Repository for PartnerClinic and ClinicAppointment tables.
 */
@Repository
public class ClinicRepository {

    private final JdbcTemplate jdbcTemplate;

    public ClinicRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<PartnerClinic> clinicRowMapper = (rs, rowNum) -> {
        PartnerClinic c = new PartnerClinic();
        c.setClinicId(rs.getInt("ClinicID"));
        c.setClinicName(rs.getString("ClinicName"));
        c.setClinicType(rs.getString("ClinicType"));
        c.setDistrict(rs.getString("District"));
        c.setAddress(rs.getString("Address"));
        c.setPhone(rs.getString("Phone"));
        c.setPriceRon(rs.getBigDecimal("PriceRon"));
        c.setPartnerDiscountPct(rs.getInt("PartnerDiscountPct"));
        c.setRating(rs.getBigDecimal("Rating"));
        return c;
    };

    private final RowMapper<ClinicAppointment> appointmentRowMapper = (rs, rowNum) -> {
        ClinicAppointment a = new ClinicAppointment();
        a.setAppointmentId(rs.getInt("AppointmentID"));
        a.setTraineeId(rs.getInt("TraineeID"));
        a.setClinicId(rs.getInt("ClinicID"));
        a.setCertificateType(rs.getString("CertificateType"));
        if (rs.getDate("AppointmentDate") != null) {
            a.setAppointmentDate(rs.getDate("AppointmentDate").toLocalDate());
        }
        a.setAppointmentTime(rs.getString("AppointmentTime"));
        a.setStatus(rs.getString("Status"));
        a.setCertificateCode(rs.getString("CertificateCode"));
        if (rs.getTimestamp("CreatedAt") != null) {
            a.setCreatedAt(rs.getTimestamp("CreatedAt").toLocalDateTime());
        }
        try {
            a.setClinicName(rs.getString("ClinicName"));
            a.setClinicDistrict(rs.getString("District"));
            a.setClinicAddress(rs.getString("Address"));
        } catch (Exception ignored) {}
        return a;
    };

    public List<PartnerClinic> findAllClinics() {
        return jdbcTemplate.query("SELECT * FROM PartnerClinic ORDER BY Rating DESC, ClinicName ASC", clinicRowMapper);
    }

    public List<PartnerClinic> findClinicsByType(String type) {
        String sql = "SELECT * FROM PartnerClinic WHERE ClinicType = ? OR ClinicType = 'Both' ORDER BY Rating DESC, ClinicName ASC";
        return jdbcTemplate.query(sql, clinicRowMapper, type);
    }

    public PartnerClinic findClinicById(Integer clinicId) {
        List<PartnerClinic> list = jdbcTemplate.query(
                "SELECT * FROM PartnerClinic WHERE ClinicID = ?", clinicRowMapper, clinicId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public List<ClinicAppointment> findAppointmentsByTraineeId(Integer traineeId) {
        String sql = """
                SELECT a.*, c.ClinicName, c.District, c.Address
                FROM ClinicAppointment a
                JOIN PartnerClinic c ON a.ClinicID = c.ClinicID
                WHERE a.TraineeID = ?
                ORDER BY a.CreatedAt DESC, a.AppointmentID DESC
                """;
        return jdbcTemplate.query(sql, appointmentRowMapper, traineeId);
    }

    public ClinicAppointment findAppointmentById(Integer appointmentId) {
        String sql = """
                SELECT a.*, c.ClinicName, c.District, c.Address
                FROM ClinicAppointment a
                JOIN PartnerClinic c ON a.ClinicID = c.ClinicID
                WHERE a.AppointmentID = ?
                """;
        List<ClinicAppointment> list = jdbcTemplate.query(sql, appointmentRowMapper, appointmentId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public Integer saveAppointment(ClinicAppointment appt) {
        String sql = """
                INSERT INTO ClinicAppointment (
                    TraineeID, ClinicID, CertificateType, AppointmentDate,
                    AppointmentTime, Status, CertificateCode
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, appt.getTraineeId());
            ps.setInt(2, appt.getClinicId());
            ps.setString(3, appt.getCertificateType());
            ps.setDate(4, Date.valueOf(appt.getAppointmentDate()));
            ps.setString(5, appt.getAppointmentTime());
            ps.setString(6, appt.getStatus());
            ps.setString(7, appt.getCertificateCode());
            return ps;
        }, keyHolder);

        Map<String, Object> keys = keyHolder.getKeys();
        if (keys != null) {
            for (Map.Entry<String, Object> e : keys.entrySet()) {
                if ("APPOINTMENTID".equalsIgnoreCase(e.getKey())) {
                    return ((Number) e.getValue()).intValue();
                }
            }
        }
        throw new IllegalStateException("Failed to retrieve generated AppointmentID");
    }

    public void updateAppointmentStatus(Integer appointmentId, String status, String certificateCode) {
        jdbcTemplate.update(
                "UPDATE ClinicAppointment SET Status = ?, CertificateCode = COALESCE(?, CertificateCode) WHERE AppointmentID = ?",
                status, certificateCode, appointmentId);
    }

    public boolean hasCompletedCertificate(Integer traineeId, String certificateType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ClinicAppointment WHERE TraineeID = ? AND CertificateType = ? AND Status = 'Completed'",
                Integer.class, traineeId, certificateType);
        return count != null && count > 0;
    }

    public boolean hasActiveOrCompletedCertificate(Integer traineeId, String certificateType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ClinicAppointment WHERE TraineeID = ? AND CertificateType = ? AND Status IN ('Booked', 'Completed')",
                Integer.class, traineeId, certificateType);
        return count != null && count > 0;
    }
}
