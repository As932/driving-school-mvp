package com.drivingschool.repository;

import com.drivingschool.model.InstructorReview;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for InstructorReview table (trainee ratings & written feedback on instructors).
 */
@Repository
public class InstructorReviewRepository {

    private final JdbcTemplate jdbcTemplate;

    public InstructorReviewRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<InstructorReview> reviewRowMapper = (rs, rowNum) -> {
        InstructorReview review = new InstructorReview();
        review.setReviewId(rs.getInt("ReviewID"));
        review.setInstructorId(rs.getInt("InstructorID"));
        review.setTraineeId(rs.getInt("TraineeID"));
        review.setRating(rs.getInt("Rating"));
        review.setComment(rs.getString("Comment"));
        if (rs.getTimestamp("CreatedAt") != null) {
            review.setCreatedAt(rs.getTimestamp("CreatedAt").toLocalDateTime());
        }

        try {
            review.setTraineeName(rs.getString("TraineeName"));
        } catch (Exception ignored) {}

        try {
            review.setInstructorName(rs.getString("InstructorName"));
        } catch (Exception ignored) {}

        try {
            review.setLicenseCategory(rs.getString("LicenseCategory"));
        } catch (Exception ignored) {}

        return review;
    };

    public List<InstructorReview> findByInstructorId(Integer instructorId) {
        String sql = """
                SELECT r.*,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       t.LicenseCategory,
                       CONCAT(i.FirstName, ' ', i.LastName) AS InstructorName
                FROM InstructorReview r
                JOIN Trainee t ON r.TraineeID = t.TraineeID
                JOIN Instructor i ON r.InstructorID = i.InstructorID
                WHERE r.InstructorID = ?
                ORDER BY r.CreatedAt DESC
                """;
        return jdbcTemplate.query(sql, reviewRowMapper, instructorId);
    }

    public InstructorReview findByInstructorAndTrainee(Integer instructorId, Integer traineeId) {
        String sql = """
                SELECT r.*,
                       CONCAT(t.FirstName, ' ', t.LastName) AS TraineeName,
                       t.LicenseCategory,
                       CONCAT(i.FirstName, ' ', i.LastName) AS InstructorName
                FROM InstructorReview r
                JOIN Trainee t ON r.TraineeID = t.TraineeID
                JOIN Instructor i ON r.InstructorID = i.InstructorID
                WHERE r.InstructorID = ? AND r.TraineeID = ?
                """;
        List<InstructorReview> list = jdbcTemplate.query(sql, reviewRowMapper, instructorId, traineeId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public void saveOrUpdate(Integer instructorId, Integer traineeId, Integer rating, String comment) {
        InstructorReview existing = findByInstructorAndTrainee(instructorId, traineeId);
        if (existing != null) {
            String updateSql = """
                    UPDATE InstructorReview
                    SET Rating = ?, Comment = ?, CreatedAt = CURRENT_TIMESTAMP
                    WHERE ReviewID = ?
                    """;
            jdbcTemplate.update(updateSql, rating, comment, existing.getReviewId());
        } else {
            String insertSql = """
                    INSERT INTO InstructorReview (InstructorID, TraineeID, Rating, Comment)
                    VALUES (?, ?, ?, ?)
                    """;
            jdbcTemplate.update(insertSql, instructorId, traineeId, rating, comment);
        }
    }

    public Double getAverageRating(Integer instructorId) {
        String sql = "SELECT COALESCE(AVG(CAST(Rating AS DOUBLE)), 0.0) FROM InstructorReview WHERE InstructorID = ?";
        Double avg = jdbcTemplate.queryForObject(sql, Double.class, instructorId);
        return avg != null ? avg : 0.0;
    }

    public Integer getReviewCount(Integer instructorId) {
        String sql = "SELECT COUNT(*) FROM InstructorReview WHERE InstructorID = ?";
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, instructorId);
        return count != null ? count : 0;
    }

    public void delete(Integer reviewId) {
        jdbcTemplate.update("DELETE FROM InstructorReview WHERE ReviewID = ?", reviewId);
    }
}
