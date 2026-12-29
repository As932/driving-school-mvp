package com.drivingschool.service.drpciv;

import com.drivingschool.model.DrpcivExamSlot;
import com.drivingschool.model.Exam;
import com.drivingschool.model.Trainee;

import java.util.List;

/**
 * Gateway abstraction for synchronizing theoretical and practical exam appointments
 * with the Romanian DRPCIV / DGPCI system.
 * Currently backed by MockDrpcivGateway; ready to be swapped for an accredited DGPCI API client.
 */
public interface DrpcivGateway {

    String getGatewayName();

    List<DrpcivExamSlot> fetchLatestBucharestSlots();

    String reserveSlot(DrpcivExamSlot slot, Trainee trainee);

    boolean cancelReservation(String confirmationCode);

    String generateConfirmationCode(String examType, Integer examId);

    String defaultCenterForType(String examType);
}
