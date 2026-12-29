package com.drivingschool.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.*;

/**
 * Exam model class
 * Corresponds to the Exam table in the database, including DRPCIV sync metadata.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Exam {

    private Integer examId;
    private String examType;
    private LocalDate scheduledDate;
    private String status;
    private Integer traineeId;

    // DRPCIV Synchronization metadata
    private String drpcivConfirmationCode;
    private String examCenter;
    private String slotTime;
    private String drpcivSyncStatus; // SYNCED, PENDING_SYNC, CANCELLED, LOCAL_ONLY
    private LocalDateTime lastSyncedAt;

    // For joins - not in database
    private String traineeName;

    public boolean isUpcoming() {
        return "Scheduled".equals(status) && scheduledDate != null &&
                (scheduledDate.isAfter(LocalDate.now()) || scheduledDate.isEqual(LocalDate.now()));
    }

    public boolean isPast() {
        return scheduledDate != null && scheduledDate.isBefore(LocalDate.now());
    }

    public boolean isSynced() {
        return "SYNCED".equalsIgnoreCase(drpcivSyncStatus);
    }
}
