package com.drivingschool.model;

import lombok.*;

import java.time.LocalDateTime;

/**
 * Trainee request to change their assigned instructor (requires Admin approval).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstructorChangeRequest {

    private Integer requestId;
    private Integer traineeId;
    private Integer currentInstructorId;
    private Integer requestedInstructorId;
    private String reason;
    private String status; // PENDING, APPROVED, REJECTED
    private LocalDateTime createdAt;

    // Joined display fields
    private String traineeName;
    private String currentInstructorName;
    private String requestedInstructorName;
}
