package com.drivingschool.model;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents the driving school's SaaS subscription tier & enrollment commission rate.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SchoolSubscription {

    private Integer schoolSubId;
    private String schoolName;
    private String city;
    private String planTier;            // STARTER, PRO, ENTERPRISE
    private BigDecimal monthlyFee;
    private BigDecimal commissionRatePct;
    private Boolean isActive;
    private LocalDateTime updatedAt;
}
