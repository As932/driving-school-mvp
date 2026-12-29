package com.drivingschool.service.drpciv;

import com.drivingschool.model.DrpcivExamSlot;
import com.drivingschool.model.Trainee;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulated Bucharest DGPCI / DRPCIV Gateway for MVP demonstration.
 * Generates realistic Bucharest exam center availability (Sos. Pipera 49 + Bucharest exam zones)
 * and official-format confirmation codes.
 */
@Component
public class MockDrpcivGateway implements DrpcivGateway {

    @Override
    public String getGatewayName() {
        return "Bucharest DGPCI/DRPCIV Simulator (API-Ready Gateway)";
    }

    @Override
    public List<DrpcivExamSlot> fetchLatestBucharestSlots() {
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();

        return List.of(
                // Theoretical (Sala) — DGPCI Bucuresti, Sos. Pipera nr. 49 (late Dec 2026 -> Jan 2027)
                new DrpcivExamSlot(null, "DGPCI-B-TH-01", "Theoretical",
                        "DGPCI Bucuresti — Sos. Pipera 49 (Sala A)", today.plusDays(2), "08:30", 25, 9, now),
                new DrpcivExamSlot(null, "DGPCI-B-TH-02", "Theoretical",
                        "DGPCI Bucuresti — Sos. Pipera 49 (Sala B)", today.plusDays(8), "11:00", 25, 14, now),
                new DrpcivExamSlot(null, "DGPCI-B-TH-03", "Theoretical",
                        "DGPCI Bucuresti — Sos. Pipera 49 (Sala A)", today.plusDays(15), "14:00", 25, 6, now),
                new DrpcivExamSlot(null, "DGPCI-B-TH-04", "Theoretical",
                        "DGPCI Bucuresti — Sos. Pipera 49 (Sala C)", today.plusDays(22), "09:30", 25, 18, now),

                // Practical (Traseu) — Real Bucharest DRPCIV Exam Start Points (late Dec 2026 -> Jan 2027)
                new DrpcivExamSlot(null, "DGPCI-B-PR-01", "Practical",
                        "Bucharest Traseu — Pipera (DRPCIV Exam HQ)", today.plusDays(3), "09:00", 8, 3, now),
                new DrpcivExamSlot(null, "DGPCI-B-PR-02", "Practical",
                        "Bucharest Traseu — Piata Victoriei & Arcul de Triumf", today.plusDays(10), "10:30", 8, 5, now),
                new DrpcivExamSlot(null, "DGPCI-B-PR-03", "Practical",
                        "Bucharest Traseu — Titan & Parcul IOR", today.plusDays(17), "08:30", 8, 4, now),
                new DrpcivExamSlot(null, "DGPCI-B-PR-04", "Practical",
                        "Bucharest Traseu — Drumul Taberei & Cotroceni", today.plusDays(24), "13:00", 8, 6, now)
        );
    }

    @Override
    public String reserveSlot(DrpcivExamSlot slot, Trainee trainee) {
        String typePrefix = "Theoretical".equalsIgnoreCase(slot.getExamType()) ? "TH" : "PR";
        String cat = trainee.getLicenseCategory() != null ? trainee.getLicenseCategory() : "B";
        int randomSuffix = ThreadLocalRandom.current().nextInt(1000, 9999);
        return "DRPCIV-" + cat + "-" + typePrefix + "-" + LocalDate.now().getYear() + "-" + randomSuffix;
    }

    @Override
    public boolean cancelReservation(String confirmationCode) {
        // Simulated remote cancellation succeeds cleanly
        return true;
    }

    @Override
    public String generateConfirmationCode(String examType, Integer examId) {
        String typePrefix = "Theoretical".equalsIgnoreCase(examType) ? "TH" : "PR";
        return String.format("DRPCIV-B-%s-%d-%04d", typePrefix, LocalDate.now().getYear(),
                examId != null ? (1000 + (examId * 37) % 8999) : 1001);
    }

    @Override
    public String defaultCenterForType(String examType) {
        if ("Theoretical".equalsIgnoreCase(examType)) {
            return "DGPCI Bucuresti — Sos. Pipera 49 (Sala A)";
        }
        return "Bucharest Traseu — Pipera (DRPCIV Exam HQ)";
    }
}
