package com.drivingschool.model;

import lombok.*;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * AvailabilitySlot model class
 * Corresponds to the InstructorAvailability table for self-service lesson booking.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AvailabilitySlot {

    private Integer slotId;
    private Integer instructorId;
    private LocalDateTime startDateTime;
    private LocalDateTime endDateTime;
    private Boolean isBooked;
    private Integer sessionId;
    private String notes;

    // Joined display fields
    private String instructorName;
    private String traineeName;
    private String carInfo;

    public double getDurationHours() {
        if (startDateTime != null && endDateTime != null) {
            return Duration.between(startDateTime, endDateTime).toMinutes() / 60.0;
        }
        return 0.0;
    }

    public boolean isAvailable() {
        return (isBooked == null || !isBooked) && startDateTime != null && startDateTime.isAfter(LocalDateTime.now());
    }

    public boolean isUpcoming() {
        return startDateTime != null && startDateTime.isAfter(LocalDateTime.now());
    }
}
