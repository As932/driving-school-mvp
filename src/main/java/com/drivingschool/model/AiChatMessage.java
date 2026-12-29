package com.drivingschool.model;

import lombok.*;

import java.time.LocalDateTime;

/**
 * Stores a Q&A exchange between a trainee and the AI Traffic Law Assistant.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiChatMessage {

    private Integer messageId;
    private Integer traineeId;
    private String userQuestion;
    private String aiAnswer;
    private String matchedTopic;
    private String poweredBy;       // "Built-in Driving AI" or "Gemini AI"
    private LocalDateTime createdAt;
}
