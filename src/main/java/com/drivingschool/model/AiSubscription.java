package com.drivingschool.model;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a trainee's AI Study Hub subscription plan (FREE vs AI_PRO).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiSubscription {

    private Integer subscriptionId;
    private Integer traineeId;
    private String planName;        // FREE or AI_PRO
    private BigDecimal monthlyFee;
    private Boolean isActive;
    private LocalDateTime activatedAt;
    private Integer freeQuestionsUsed;

    public boolean isProActive() {
        return Boolean.TRUE.equals(isActive) && "AI_PRO".equalsIgnoreCase(planName);
    }
}
