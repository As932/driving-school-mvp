package com.drivingschool.model;

import lombok.*;

import java.time.LocalDateTime;

/**
 * Record of a trainee's completed theory quiz attempt.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuizAttempt {

    private Integer attemptId;
    private Integer traineeId;
    private String quizMode;        // STANDARD, PERSONALIZED, TOPIC
    private String topicFocus;
    private Integer totalQuestions;
    private Integer correctCount;
    private LocalDateTime createdAt;

    public int getScorePercentage() {
        if (totalQuestions == null || totalQuestions == 0 || correctCount == null) {
            return 0;
        }
        return (int) Math.round((correctCount * 100.0) / totalQuestions);
    }

    // DRPCIV exam pass threshold is ~85% (22/26 = 84.6%)
    public boolean isPassed() {
        return getScorePercentage() >= 80;
    }
}
