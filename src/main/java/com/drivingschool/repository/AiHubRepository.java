package com.drivingschool.repository;

import com.drivingschool.model.AiChatMessage;
import com.drivingschool.model.AiSubscription;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

/**
 * Repository for AiSubscription (AI Premium plan) and AiChatMessage (Q&A history).
 */
@Repository
public class AiHubRepository {

    private final JdbcTemplate jdbcTemplate;

    public AiHubRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<AiSubscription> subscriptionRowMapper = (rs, rowNum) -> {
        AiSubscription sub = new AiSubscription();
        sub.setSubscriptionId(rs.getInt("SubscriptionID"));
        sub.setTraineeId(rs.getInt("TraineeID"));
        sub.setPlanName(rs.getString("PlanName"));
        sub.setMonthlyFee(rs.getBigDecimal("MonthlyFee"));
        sub.setIsActive(rs.getBoolean("IsActive"));
        if (rs.getTimestamp("ActivatedAt") != null) {
            sub.setActivatedAt(rs.getTimestamp("ActivatedAt").toLocalDateTime());
        }
        sub.setFreeQuestionsUsed(rs.getInt("FreeQuestionsUsed"));
        return sub;
    };

    private final RowMapper<AiChatMessage> chatRowMapper = (rs, rowNum) -> {
        AiChatMessage msg = new AiChatMessage();
        msg.setMessageId(rs.getInt("MessageID"));
        msg.setTraineeId(rs.getInt("TraineeID"));
        msg.setUserQuestion(rs.getString("UserQuestion"));
        msg.setAiAnswer(rs.getString("AiAnswer"));
        msg.setMatchedTopic(rs.getString("MatchedTopic"));
        msg.setPoweredBy(rs.getString("PoweredBy"));
        if (rs.getTimestamp("CreatedAt") != null) {
            msg.setCreatedAt(rs.getTimestamp("CreatedAt").toLocalDateTime());
        }
        return msg;
    };

    public AiSubscription findOrCreateSubscription(Integer traineeId) {
        List<AiSubscription> list = jdbcTemplate.query(
                "SELECT * FROM AiSubscription WHERE TraineeID = ?", subscriptionRowMapper, traineeId);
        if (!list.isEmpty()) {
            return list.getFirst();
        }

        jdbcTemplate.update(
                "INSERT INTO AiSubscription (TraineeID, PlanName, MonthlyFee, IsActive, FreeQuestionsUsed) VALUES (?, 'FREE', 0.00, FALSE, 0)",
                traineeId);

        return jdbcTemplate.query(
                "SELECT * FROM AiSubscription WHERE TraineeID = ?", subscriptionRowMapper, traineeId).getFirst();
    }

    public void activateProPlan(Integer traineeId, BigDecimal monthlyFee) {
        findOrCreateSubscription(traineeId);
        jdbcTemplate.update("""
                UPDATE AiSubscription
                SET PlanName = 'AI_PRO',
                    MonthlyFee = ?,
                    IsActive = TRUE,
                    ActivatedAt = CURRENT_TIMESTAMP
                WHERE TraineeID = ?
                """, monthlyFee, traineeId);
    }

    public void downgradeToFreePlan(Integer traineeId) {
        findOrCreateSubscription(traineeId);
        jdbcTemplate.update("""
                UPDATE AiSubscription
                SET PlanName = 'FREE',
                    MonthlyFee = 0.00,
                    IsActive = FALSE
                WHERE TraineeID = ?
                """, traineeId);
    }

    public void incrementFreeQuestionsUsed(Integer traineeId) {
        findOrCreateSubscription(traineeId);
        jdbcTemplate.update(
                "UPDATE AiSubscription SET FreeQuestionsUsed = FreeQuestionsUsed + 1 WHERE TraineeID = ?",
                traineeId);
    }

    public int countActiveProSubscribers() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM AiSubscription WHERE IsActive = TRUE AND PlanName = 'AI_PRO'", Integer.class);
        return count != null ? count : 0;
    }

    public BigDecimal getMonthlyAiRecurringRevenue() {
        BigDecimal total = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(MonthlyFee), 0) FROM AiSubscription WHERE IsActive = TRUE AND PlanName = 'AI_PRO'",
                BigDecimal.class);
        return total != null ? total : BigDecimal.ZERO;
    }

    public void saveChatMessage(Integer traineeId, String userQuestion, String aiAnswer, String matchedTopic, String poweredBy) {
        jdbcTemplate.update("""
                INSERT INTO AiChatMessage (TraineeID, UserQuestion, AiAnswer, MatchedTopic, PoweredBy, CreatedAt)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, traineeId, userQuestion, aiAnswer, matchedTopic, poweredBy);
    }

    public List<AiChatMessage> findRecentChatMessages(Integer traineeId, int limit) {
        String sql = "SELECT * FROM AiChatMessage WHERE TraineeID = ? ORDER BY CreatedAt DESC, MessageID DESC LIMIT ?";
        return jdbcTemplate.query(sql, chatRowMapper, traineeId, limit);
    }
}
