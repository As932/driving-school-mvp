package com.drivingschool.model;

import lombok.*;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Partner medical clinic or psychological office in Bucharest.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PartnerClinic {

    private Integer clinicId;
    private String clinicName;
    private String clinicType;          // Medical, Psychological, Both
    private String district;
    private String address;
    private String phone;
    private BigDecimal priceRon;
    private Integer partnerDiscountPct;
    private BigDecimal rating;

    public BigDecimal getDiscountedPrice() {
        if (priceRon == null) return BigDecimal.ZERO;
        int discount = partnerDiscountPct != null ? partnerDiscountPct : 0;
        BigDecimal multiplier = BigDecimal.valueOf(100 - discount)
                .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        return priceRon.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
    }

    public boolean supportsMedical() {
        return "Medical".equalsIgnoreCase(clinicType) || "Both".equalsIgnoreCase(clinicType);
    }

    public boolean supportsPsychological() {
        return "Psychological".equalsIgnoreCase(clinicType) || "Both".equalsIgnoreCase(clinicType);
    }
}
