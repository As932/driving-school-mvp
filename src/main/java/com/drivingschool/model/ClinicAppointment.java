package com.drivingschool.model;

import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Trainee appointment at a partner medical or psychological clinic for DRPCIV dosar clearance.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ClinicAppointment {

    private Integer appointmentId;
    private Integer traineeId;
    private Integer clinicId;
    private String certificateType; // Medical (Fisa Medicala) or Psychological (Aviz Psihologic)
    private LocalDate appointmentDate;
    private String appointmentTime;
    private String status;          // Booked, Completed, Cancelled
    private String certificateCode;
    private LocalDateTime createdAt;

    // Joined fields
    private String clinicName;
    private String clinicDistrict;
    private String clinicAddress;
}
