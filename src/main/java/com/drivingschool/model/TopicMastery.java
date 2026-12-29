package com.drivingschool.model;

import lombok.*;

/**
 * Computed mastery summary for a single DRPCIV theory topic.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TopicMastery {

    private String topic;
    private int totalAnswered;
    private int totalWrong;
    private int accuracyPercentage;
    private String statusLabel; // "Not Started", "Needs Focus", "Improving", "Mastered"
}
