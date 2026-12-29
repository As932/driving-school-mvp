package com.drivingschool.repository;

import com.drivingschool.model.QuizAttempt;
import com.drivingschool.model.TheoryQuestion;
import com.drivingschool.model.TopicMastery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.*;

/**
 * Repository for DRPCIV TheoryQuestion, QuizAttempt, and TraineeQuestionStat tables.
 */
@Repository
public class TheoryQuizRepository {

    private final JdbcTemplate jdbcTemplate;

    public TheoryQuizRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<TheoryQuestion> questionRowMapper = (rs, rowNum) -> {
        TheoryQuestion q = new TheoryQuestion();
        q.setQuestionId(rs.getInt("QuestionID"));
        q.setTopic(rs.getString("Topic"));
        q.setDifficulty(rs.getString("Difficulty"));
        q.setQuestionText(rs.getString("QuestionText"));
        q.setOptionA(rs.getString("OptionA"));
        q.setOptionB(rs.getString("OptionB"));
        q.setOptionC(rs.getString("OptionC"));
        q.setCorrectOption(rs.getString("CorrectOption"));
        q.setExplanation(rs.getString("Explanation"));
        return q;
    };

    private final RowMapper<QuizAttempt> attemptRowMapper = (rs, rowNum) -> {
        QuizAttempt a = new QuizAttempt();
        a.setAttemptId(rs.getInt("AttemptID"));
        a.setTraineeId(rs.getInt("TraineeID"));
        a.setQuizMode(rs.getString("QuizMode"));
        a.setTopicFocus(rs.getString("TopicFocus"));
        a.setTotalQuestions(rs.getInt("TotalQuestions"));
        a.setCorrectCount(rs.getInt("CorrectCount"));
        if (rs.getTimestamp("CreatedAt") != null) {
            a.setCreatedAt(rs.getTimestamp("CreatedAt").toLocalDateTime());
        }
        return a;
    };

    public List<TheoryQuestion> findAllQuestions() {
        return jdbcTemplate.query("SELECT * FROM TheoryQuestion ORDER BY QuestionID", questionRowMapper);
    }

    public List<TheoryQuestion> findByTopic(String topic) {
        return jdbcTemplate.query("SELECT * FROM TheoryQuestion WHERE Topic = ? ORDER BY QuestionID",
                questionRowMapper, topic);
    }

    public TheoryQuestion findQuestionById(Integer questionId) {
        List<TheoryQuestion> list = jdbcTemplate.query(
                "SELECT * FROM TheoryQuestion WHERE QuestionID = ?", questionRowMapper, questionId);
        return list.isEmpty() ? null : list.getFirst();
    }

    public List<String> findAllTopics() {
        return jdbcTemplate.queryForList("SELECT DISTINCT Topic FROM TheoryQuestion ORDER BY Topic", String.class);
    }

    public List<TheoryQuestion> findPreviouslyWrongQuestions(Integer traineeId) {
        String sql = """
                SELECT q.*
                FROM TheoryQuestion q
                JOIN TraineeQuestionStat s ON q.QuestionID = s.QuestionID
                WHERE s.TraineeID = ? AND (s.LastWrong = TRUE OR s.TimesWrong > 0)
                ORDER BY s.LastWrong DESC, s.TimesWrong DESC, s.LastAnsweredAt ASC
                """;
        return jdbcTemplate.query(sql, questionRowMapper, traineeId);
    }

    public List<TheoryQuestion> findUnseenQuestions(Integer traineeId) {
        String sql = """
                SELECT q.*
                FROM TheoryQuestion q
                WHERE q.QuestionID NOT IN (
                    SELECT s.QuestionID FROM TraineeQuestionStat s WHERE s.TraineeID = ?
                )
                ORDER BY q.QuestionID
                """;
        return jdbcTemplate.query(sql, questionRowMapper, traineeId);
    }

    public void recordQuestionResult(Integer traineeId, Integer questionId, boolean isCorrect) {
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM TraineeQuestionStat WHERE TraineeID = ? AND QuestionID = ?",
                Integer.class, traineeId, questionId);

        if (exists != null && exists > 0) {
            String updateSql = """
                    UPDATE TraineeQuestionStat
                    SET TimesAnswered = TimesAnswered + 1,
                        TimesWrong = TimesWrong + ?,
                        LastWrong = ?,
                        LastAnsweredAt = CURRENT_TIMESTAMP
                    WHERE TraineeID = ? AND QuestionID = ?
                    """;
            jdbcTemplate.update(updateSql, isCorrect ? 0 : 1, !isCorrect, traineeId, questionId);
        } else {
            String insertSql = """
                    INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong, LastAnsweredAt)
                    VALUES (?, ?, 1, ?, ?, CURRENT_TIMESTAMP)
                    """;
            jdbcTemplate.update(insertSql, traineeId, questionId, isCorrect ? 0 : 1, !isCorrect);
        }
    }

    public void saveQuizAttempt(Integer traineeId, String quizMode, String topicFocus, int totalQuestions, int correctCount) {
        String sql = """
                INSERT INTO QuizAttempt (TraineeID, QuizMode, TopicFocus, TotalQuestions, CorrectCount, CreatedAt)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """;
        jdbcTemplate.update(sql, traineeId, quizMode, topicFocus, totalQuestions, correctCount);
    }

    public List<QuizAttempt> findAttemptsByTraineeId(Integer traineeId) {
        String sql = "SELECT * FROM QuizAttempt WHERE TraineeID = ? ORDER BY CreatedAt DESC, AttemptID DESC";
        return jdbcTemplate.query(sql, attemptRowMapper, traineeId);
    }

    public List<TopicMastery> getTopicMasteryForTrainee(Integer traineeId) {
        String sql = """
                SELECT q.Topic,
                       COALESCE(SUM(s.TimesAnswered), 0) AS TotalAnswered,
                       COALESCE(SUM(s.TimesWrong), 0) AS TotalWrong
                FROM TheoryQuestion q
                LEFT JOIN TraineeQuestionStat s
                       ON q.QuestionID = s.QuestionID AND s.TraineeID = ?
                GROUP BY q.Topic
                ORDER BY q.Topic
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            String topic = rs.getString("Topic");
            int answered = rs.getInt("TotalAnswered");
            int wrong = rs.getInt("TotalWrong");
            int accuracy = answered > 0 ? (int) Math.round(((answered - wrong) * 100.0) / answered) : 0;

            String status;
            if (answered == 0) {
                status = "Not Started";
            } else if (accuracy < 65) {
                status = "Needs Focus";
            } else if (accuracy < 85) {
                status = "Improving";
            } else {
                status = "Mastered";
            }

            return new TopicMastery(topic, answered, wrong, accuracy, status);
        }, traineeId);
    }
}
