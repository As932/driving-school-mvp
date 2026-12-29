package com.drivingschool.service;

import com.drivingschool.model.*;
import com.drivingschool.repository.*;
import com.drivingschool.service.drpciv.DrpcivGateway;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Coordinates Bucharest DRPCIV Exam synchronization, Romanian eligibility checks,
 * self-service exam booking/cancellation, and Admin school-wide sync.
 */
@Service
public class DrpcivExamSyncService {

    public static final double REQUIRED_PRACTICAL_HOURS = 30.0;

    private final DrpcivGateway drpcivGateway;
    private final DrpcivSlotRepository slotRepository;
    private final ExamRepository examRepository;
    private final SessionRepository sessionRepository;
    private final TheoryQuizRepository quizRepository;
    private final ClinicService clinicService;

    public DrpcivExamSyncService(DrpcivGateway drpcivGateway,
                                 DrpcivSlotRepository slotRepository,
                                 ExamRepository examRepository,
                                 SessionRepository sessionRepository,
                                 TheoryQuizRepository quizRepository,
                                 ClinicService clinicService) {
        this.drpcivGateway = drpcivGateway;
        this.slotRepository = slotRepository;
        this.examRepository = examRepository;
        this.sessionRepository = sessionRepository;
        this.quizRepository = quizRepository;
        this.clinicService = clinicService;
    }

    public String getGatewayName() {
        return drpcivGateway.getGatewayName();
    }

    @Transactional
    public int syncSlotsWithDrpciv() {
        List<DrpcivExamSlot> remoteSlots = drpcivGateway.fetchLatestBucharestSlots();
        for (DrpcivExamSlot slot : remoteSlots) {
            slotRepository.upsertSlot(slot);
        }
        return remoteSlots.size();
    }

    public List<DrpcivExamSlot> getUpcomingSlots(String filterType) {
        List<DrpcivExamSlot> slots = (filterType != null && !filterType.isBlank() && !"ALL".equalsIgnoreCase(filterType))
                ? slotRepository.findUpcomingByType(filterType)
                : slotRepository.findUpcomingSlots();

        if (slots.isEmpty() && (filterType == null || filterType.isBlank() || "ALL".equalsIgnoreCase(filterType))) {
            syncSlotsWithDrpciv();
            slots = slotRepository.findUpcomingSlots();
        }
        return slots;
    }

    public EligibilityReport checkEligibility(Trainee trainee) {
        Double hours = sessionRepository.getTotalPracticalHoursByTrainee(trainee.getTraineeId());
        double completedHours = hours != null ? hours : 0.0;
        boolean hoursMet = completedHours >= REQUIRED_PRACTICAL_HOURS;

        List<Exam> exams = examRepository.findByTraineeId(trainee.getTraineeId());
        boolean theoreticalPassed = exams.stream()
                .anyMatch(e -> "Theoretical".equals(e.getExamType())
                        && ("Passed".equals(e.getStatus()) || "Completed".equals(e.getStatus())));

        boolean hasScheduledTheoretical = exams.stream()
                .anyMatch(e -> "Theoretical".equals(e.getExamType()) && "Scheduled".equals(e.getStatus()));

        boolean hasScheduledPractical = exams.stream()
                .anyMatch(e -> "Practical".equals(e.getExamType()) && "Scheduled".equals(e.getStatus()));

        List<TopicMastery> mastery = quizRepository.getTopicMasteryForTrainee(trainee.getTraineeId());
        int totalAnswered = mastery.stream().mapToInt(TopicMastery::getTotalAnswered).sum();
        int totalWrong = mastery.stream().mapToInt(TopicMastery::getTotalWrong).sum();
        int aiAccuracy = totalAnswered > 0 ? (int) Math.round(((totalAnswered - totalWrong) * 100.0) / totalAnswered) : 0;

        boolean eligibleForTheoretical = !theoreticalPassed && !hasScheduledTheoretical;
        boolean eligibleForPractical = theoreticalPassed && hoursMet && !hasScheduledPractical;

        String practicalReason;
        if (hasScheduledPractical) {
            practicalReason = "You already have a scheduled Practical (Traseu) exam.";
        } else if (!theoreticalPassed && !hoursMet) {
            practicalReason = String.format("Requires passing Theoretical (Sala) and %.1fh more practical driving (%.1f / %.0fh).",
                    REQUIRED_PRACTICAL_HOURS - completedHours, completedHours, REQUIRED_PRACTICAL_HOURS);
        } else if (!theoreticalPassed) {
            practicalReason = "You must pass the Theoretical (Sala) exam before booking Practical (Traseu).";
        } else if (!hoursMet) {
            practicalReason = String.format("Complete %.1f more practical driving hours (%.1f / %.0fh required).",
                    REQUIRED_PRACTICAL_HOURS - completedHours, completedHours, REQUIRED_PRACTICAL_HOURS);
        } else {
            practicalReason = "Fully eligible for Bucharest DRPCIV Practical (Traseu) exam!";
        }

        boolean medicalCleared = clinicService.hasMedicalClearance(trainee.getTraineeId());
        boolean psychCleared = clinicService.hasPsychologicalClearance(trainee.getTraineeId());

        return new EligibilityReport(
                completedHours,
                REQUIRED_PRACTICAL_HOURS,
                hoursMet,
                theoreticalPassed,
                hasScheduledTheoretical,
                hasScheduledPractical,
                aiAccuracy,
                eligibleForTheoretical,
                eligibleForPractical,
                practicalReason,
                medicalCleared,
                psychCleared
        );
    }

    @Transactional
    public Exam bookDrpcivSlot(Trainee trainee, Integer drpcivSlotId, boolean demoOverride) {
        DrpcivExamSlot slot = slotRepository.findById(drpcivSlotId);
        if (slot == null) {
            throw new IllegalArgumentException("Selected DRPCIV exam slot was not found.");
        }
        if (slot.getExamDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Cannot book a DRPCIV exam slot in the past.");
        }
        if (!slot.hasSeatsAvailable()) {
            throw new IllegalArgumentException("No remaining seats in this DRPCIV slot. Please choose another date.");
        }

        EligibilityReport eligibility = checkEligibility(trainee);

        if ("Theoretical".equals(slot.getExamType())) {
            if (eligibility.isHasScheduledTheoretical()) {
                throw new IllegalArgumentException("You already have a scheduled Theoretical (Sala) exam. Cancel it first to reschedule.");
            }
            if (eligibility.isTheoreticalPassed() && !demoOverride) {
                throw new IllegalArgumentException("You have already passed the Theoretical (Sala) exam.");
            }
        } else if ("Practical".equals(slot.getExamType())) {
            if (eligibility.isHasScheduledPractical()) {
                throw new IllegalArgumentException("You already have a scheduled Practical (Traseu) exam. Cancel it first to reschedule.");
            }
            if (!eligibility.isEligibleForPractical() && !demoOverride) {
                throw new IllegalStateException("Not yet eligible for Practical (Traseu): " + eligibility.getPracticalReason());
            }
        }

        int updated = slotRepository.decrementSeat(drpcivSlotId);
        if (updated == 0) {
            throw new IllegalStateException("This DRPCIV seat was just taken. Please pick another slot.");
        }

        String confirmationCode = drpcivGateway.reserveSlot(slot, trainee);

        Exam exam = new Exam();
        exam.setExamType(slot.getExamType());
        exam.setScheduledDate(slot.getExamDate());
        exam.setStatus("Scheduled");
        exam.setTraineeId(trainee.getTraineeId());
        exam.setDrpcivConfirmationCode(confirmationCode);
        exam.setExamCenter(slot.getExamCenter());
        exam.setSlotTime(slot.getSlotTime());
        exam.setDrpcivSyncStatus("SYNCED");
        exam.setLastSyncedAt(LocalDateTime.now());

        Integer examId = examRepository.save(exam);
        exam.setExamId(examId);
        return exam;
    }

    @Transactional
    public void cancelDrpcivExam(Integer examId, Integer traineeId) {
        Exam exam = examRepository.findById(examId);
        if (exam == null || !traineeId.equals(exam.getTraineeId())) {
            throw new IllegalArgumentException("Exam appointment not found.");
        }
        if (!"Scheduled".equals(exam.getStatus())) {
            throw new IllegalArgumentException("Only scheduled exam appointments can be cancelled.");
        }

        if (exam.getDrpcivConfirmationCode() != null) {
            drpcivGateway.cancelReservation(exam.getDrpcivConfirmationCode());
        }

        slotRepository.incrementSeatMatching(
                exam.getExamType(), exam.getExamCenter(), exam.getScheduledDate(), exam.getSlotTime());

        exam.setStatus("Cancelled");
        exam.setDrpcivSyncStatus("CANCELLED");
        exam.setLastSyncedAt(LocalDateTime.now());
        examRepository.update(exam);
    }

    @Transactional
    public SyncSummary syncAllWithDrpciv() {
        int slotsSynced = syncSlotsWithDrpciv();
        List<Exam> allExams = examRepository.findAll();
        int examsUpdated = 0;
        LocalDateTime now = LocalDateTime.now();

        for (Exam exam : allExams) {
            if ("Cancelled".equals(exam.getStatus())) {
                continue;
            }
            if (exam.getDrpcivConfirmationCode() == null || exam.getDrpcivConfirmationCode().isBlank()) {
                exam.setDrpcivConfirmationCode(drpcivGateway.generateConfirmationCode(exam.getExamType(), exam.getExamId()));
            }
            if (exam.getExamCenter() == null || exam.getExamCenter().isBlank()) {
                exam.setExamCenter(drpcivGateway.defaultCenterForType(exam.getExamType()));
            }
            if (exam.getSlotTime() == null || exam.getSlotTime().isBlank()) {
                exam.setSlotTime("Theoretical".equals(exam.getExamType()) ? "09:00" : "10:30");
            }
            exam.setDrpcivSyncStatus("SYNCED");
            exam.setLastSyncedAt(now);
            examRepository.update(exam);
            examsUpdated++;
        }

        return new SyncSummary(slotsSynced, examsUpdated, now);
    }

    public int getSyncedExamsCount() {
        return examRepository.countSynced();
    }

    @Getter
    @AllArgsConstructor
    public static class EligibilityReport {
        private final double practicalHoursCompleted;
        private final double requiredPracticalHours;
        private final boolean practicalHoursMet;
        private final boolean theoreticalPassed;
        private final boolean hasScheduledTheoretical;
        private final boolean hasScheduledPractical;
        private final int aiTheoryAccuracy;
        private final boolean eligibleForTheoretical;
        private final boolean eligibleForPractical;
        private final String practicalReason;
        private final boolean medicalCleared;
        private final boolean psychCleared;

        public boolean isDosarComplete() {
            return medicalCleared && psychCleared;
        }
    }

    @Getter
    @AllArgsConstructor
    public static class SyncSummary {
        private final int slotsRefreshed;
        private final int examsSynced;
        private final LocalDateTime syncedAt;
    }
}
