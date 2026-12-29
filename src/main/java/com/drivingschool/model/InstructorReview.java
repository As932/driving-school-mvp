package com.drivingschool.model;

import lombok.*;

import java.time.LocalDateTime;

/**
 * InstructorReview model class
 * Corresponds to the InstructorReview table for trainee ratings and feedback on instructors.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstructorReview {

    private Integer reviewId;
    private Integer instructorId;
    private Integer traineeId;
    private Integer rating; // 1 to 5
    private String comment;
    private LocalDateTime createdAt;

    // Joined display fields
    private String traineeName;
    private String instructorName;
    private String licenseCategory;
}
