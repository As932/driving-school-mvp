package com.drivingschool.model;

import lombok.*;

/**
 * DRPCIV-style theory question in the AI Study Hub bank.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TheoryQuestion {

    private Integer questionId;
    private String topic;
    private String difficulty;      // Easy, Medium, Hard
    private String questionText;
    private String optionA;
    private String optionB;
    private String optionC;
    private String correctOption;   // A, B, or C
    private String explanation;

    // Transient adaptive tag shown during Personalized AI Quizzes
    private String adaptiveReason;  // e.g., "Previously Missed", "Weak Topic Focus", "New Challenge"

    public String getOptionText(String letter) {
        if ("A".equalsIgnoreCase(letter)) return optionA;
        if ("B".equalsIgnoreCase(letter)) return optionB;
        if ("C".equalsIgnoreCase(letter)) return optionC;
        return "Unanswered";
    }
}
