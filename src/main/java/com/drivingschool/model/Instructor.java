package com.drivingschool.model;

import java.time.LocalDate;
import lombok.*;

/**
 * Instructor model class
 * Corresponds to the Instructor table in the database
 */

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Instructor {

    private Integer instructorId;
    private Integer userId;
    private String firstName;
    private String lastName;
    private String phone;
    private LocalDate hireDate;

    // for joins - not in database
    private String username;
    private String email;

    // enriched display fields for directory, ratings & availability
    private Double averageRating;
    private Integer reviewCount;
    private String carInfo;
    private String transmissionType;
    private Integer openSlotsCount;

    public String getFullName() {
        return (firstName != null ? firstName : "") + " " + (lastName != null ? lastName : "");
    }

    public boolean isTopRated() {
        return averageRating != null && averageRating >= 4.5 && reviewCount != null && reviewCount >= 2;
    }

    public int getYearsOfExperience() {
        if (hireDate == null) {
            return 0;
        }
        return Math.max(0, LocalDate.now().getYear() - hireDate.getYear());
    }
}
