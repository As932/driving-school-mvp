package com.drivingschool.service;

import com.drivingschool.model.Payment;
import com.drivingschool.model.SchoolSubscription;
import com.drivingschool.repository.PaymentRepository;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages the 3 Business Model Canvas revenue streams + simulated online trainee payments:
 * 1. School SaaS monthly subscription (Abonament SaaS)
 * 2. Intermediation commission on enrollment payments (Comision de intermediere)
 * 3. Trainee AI Pro monthly subscriptions (Taxa servicii AI pentru elevi)
 */
@Service
public class SaaSRevenueService {

    private final JdbcTemplate jdbcTemplate;
    private final PaymentRepository paymentRepository;
    private final AiStudyHubService aiStudyHubService;

    private final RowMapper<SchoolSubscription> subRowMapper = (rs, rowNum) -> {
        SchoolSubscription s = new SchoolSubscription();
        s.setSchoolSubId(rs.getInt("SchoolSubID"));
        s.setSchoolName(rs.getString("SchoolName"));
        s.setCity(rs.getString("City"));
        s.setPlanTier(rs.getString("PlanTier"));
        s.setMonthlyFee(rs.getBigDecimal("MonthlyFee"));
        s.setCommissionRatePct(rs.getBigDecimal("CommissionRatePct"));
        s.setIsActive(rs.getBoolean("IsActive"));
        if (rs.getTimestamp("UpdatedAt") != null) {
            s.setUpdatedAt(rs.getTimestamp("UpdatedAt").toLocalDateTime());
        }
        return s;
    };

    public SaaSRevenueService(JdbcTemplate jdbcTemplate,
                              PaymentRepository paymentRepository,
                              AiStudyHubService aiStudyHubService) {
        this.jdbcTemplate = jdbcTemplate;
        this.paymentRepository = paymentRepository;
        this.aiStudyHubService = aiStudyHubService;
    }

    public SchoolSubscription getOrCreateSchoolSubscription() {
        List<SchoolSubscription> list = jdbcTemplate.query(
                "SELECT * FROM SchoolSubscription ORDER BY SchoolSubID ASC LIMIT 1", subRowMapper);
        if (!list.isEmpty()) {
            return list.getFirst();
        }

        jdbcTemplate.update("""
                INSERT INTO SchoolSubscription (SchoolName, City, PlanTier, MonthlyFee, CommissionRatePct, IsActive)
                VALUES ('DriveSmart Bucuresti', 'Bucharest', 'PRO', 499.00, 5.00, TRUE)
                """);
        return jdbcTemplate.query(
                "SELECT * FROM SchoolSubscription ORDER BY SchoolSubID ASC LIMIT 1", subRowMapper).getFirst();
    }

    @Transactional
    public SchoolSubscription updateSchoolPlan(String planTier) {
        SchoolSubscription current = getOrCreateSchoolSubscription();
        String tier = planTier != null ? planTier.toUpperCase() : "PRO";

        BigDecimal fee;
        BigDecimal commissionPct;
        switch (tier) {
            case "STARTER" -> {
                fee = new BigDecimal("299.00");
                commissionPct = new BigDecimal("7.00");
            }
            case "ENTERPRISE" -> {
                fee = new BigDecimal("899.00");
                commissionPct = new BigDecimal("3.00");
            }
            default -> {
                tier = "PRO";
                fee = new BigDecimal("499.00");
                commissionPct = new BigDecimal("5.00");
            }
        }

        jdbcTemplate.update("""
                UPDATE SchoolSubscription
                SET PlanTier = ?, MonthlyFee = ?, CommissionRatePct = ?, UpdatedAt = CURRENT_TIMESTAMP
                WHERE SchoolSubID = ?
                """, tier, fee, commissionPct, current.getSchoolSubId());

        return getOrCreateSchoolSubscription();
    }

    public PlatformRevenueSummary getPlatformRevenueSummary() {
        SchoolSubscription schoolSub = getOrCreateSchoolSubscription();
        BigDecimal totalEnrollments = paymentRepository.getTotalRevenue();
        if (totalEnrollments == null) {
            totalEnrollments = BigDecimal.ZERO;
        }

        BigDecimal commissionRate = schoolSub.getCommissionRatePct();
        BigDecimal commissionEarned = totalEnrollments
                .multiply(commissionRate)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

        int aiProCount = aiStudyHubService.getActiveProSubscribersCount();
        BigDecimal aiMonthlyRevenue = aiStudyHubService.getMonthlyAiRevenue();
        BigDecimal saasFee = schoolSub.getMonthlyFee();

        BigDecimal combinedTotal = saasFee.add(commissionEarned).add(aiMonthlyRevenue);

        return new PlatformRevenueSummary(
                schoolSub,
                totalEnrollments,
                commissionRate,
                commissionEarned,
                aiProCount,
                aiMonthlyRevenue,
                combinedTotal
        );
    }

    @Transactional
    public Payment processOnlineTraineePayment(Integer traineeId, BigDecimal amount,
                                               String cardHolder, String cardLast4) {
        if (amount == null || amount.compareTo(BigDecimal.TEN) < 0 || amount.compareTo(new BigDecimal("10000")) > 0) {
            throw new IllegalArgumentException("Payment amount must be between 10 and 10,000 RON.");
        }
        if (cardHolder == null || cardHolder.isBlank()) {
            throw new IllegalArgumentException("Cardholder name is required.");
        }
        String digits = cardLast4 != null ? cardLast4.replaceAll("[^0-9]", "") : "";
        String safeLast4 = digits.length() >= 4 ? digits.substring(digits.length() - 4) : "4242";
        String refCode = "PAY-" + LocalDate.now().getYear() + "-" + ThreadLocalRandom.current().nextInt(10000, 99999);

        Payment payment = new Payment();
        payment.setTraineeId(traineeId);
        payment.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        payment.setPaymentDate(LocalDate.now());
        payment.setPaymentMethod("Card");
        payment.setDetails("Online Card (**** " + safeLast4 + ") • " + refCode);

        Integer id = paymentRepository.save(payment);
        payment.setPaymentId(id);
        return payment;
    }

    @Getter
    @AllArgsConstructor
    public static class PlatformRevenueSummary {
        private final SchoolSubscription schoolSubscription;
        private final BigDecimal totalSchoolEnrollmentPayments;
        private final BigDecimal commissionRatePct;
        private final BigDecimal intermediationCommissionEarned;
        private final int aiProSubscribers;
        private final BigDecimal aiProMonthlyRevenue;
        private final BigDecimal totalPlatformValue;
    }
}
