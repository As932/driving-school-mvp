package com.drivingschool.model;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Practice or DRPCIV exam simulation route stored in the database.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PracticeRoute {

    private Integer routeId;
    private String routeName;
    private String city;
    private String startZone;
    private String difficulty;      // Beginner, Intermediate, Exam Simulation
    private Integer estimatedMinutes;
    private BigDecimal distanceKm;
    private String focusSkills;
    private String checkpointsJson;
    private String tips;
    private String createdByRole;   // ADMIN, INSTRUCTOR, TRAINEE
    private Integer createdByUserId;
    private Boolean isRecommended;
    private LocalDateTime createdAt;

    // Parsed checkpoints for server-side rendering
    private List<RouteCheckpoint> checkpoints = new ArrayList<>();
}
