package com.drivingschool.model;

import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Represents a Bucharest DRPCIV exam appointment slot retrieved via the DRPCIV Sync Gateway.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DrpcivExamSlot {

    private Integer drpcivSlotId;
    private String externalSlotCode;
    private String examType;        // Theoretical or Practical
    private String examCenter;
    private LocalDate examDate;
    private String slotTime;
    private Integer totalSeats;
    private Integer availableSeats;
    private LocalDateTime lastSyncedAt;

    public boolean hasSeatsAvailable() {
        return availableSeats != null && availableSeats > 0;
    }
}
