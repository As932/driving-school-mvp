package com.drivingschool.service;

import com.drivingschool.model.AvailabilitySlot;
import com.drivingschool.model.Instructor;
import com.drivingschool.model.Session;
import com.drivingschool.model.Trainee;
import com.drivingschool.repository.AvailabilityRepository;
import com.drivingschool.repository.InstructorRepository;
import com.drivingschool.repository.SessionRepository;
import com.drivingschool.repository.TraineeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Service handling self-service scheduling for both instructors and trainees.
 */
@Service
public class BookingService {

    private final AvailabilityRepository availabilityRepository;
    private final SessionRepository sessionRepository;
    private final InstructorRepository instructorRepository;
    private final TraineeRepository traineeRepository;

    public BookingService(AvailabilityRepository availabilityRepository,
                          SessionRepository sessionRepository,
                          InstructorRepository instructorRepository,
                          TraineeRepository traineeRepository) {
        this.availabilityRepository = availabilityRepository;
        this.sessionRepository = sessionRepository;
        this.instructorRepository = instructorRepository;
        this.traineeRepository = traineeRepository;
    }

    public List<AvailabilitySlot> getInstructorSlots(Integer instructorId) {
        return availabilityRepository.findByInstructorId(instructorId);
    }

    public List<AvailabilitySlot> getAvailableSlotsForInstructor(Integer instructorId) {
        return availabilityRepository.findUpcomingAvailableByInstructorId(instructorId);
    }

    public List<AvailabilitySlot> getAllAvailableSlots() {
        return availabilityRepository.findAllUpcomingAvailable();
    }

    @Transactional
    public Integer createAvailabilitySlot(Integer instructorId, LocalDate date, LocalTime startTime,
                                          int durationMinutes, String notes) {
        if (date == null || startTime == null) {
            throw new IllegalArgumentException("Date and start time are required.");
        }
        if (durationMinutes < 30 || durationMinutes > 240) {
            throw new IllegalArgumentException("Duration must be between 30 and 240 minutes.");
        }

        LocalDateTime start = LocalDateTime.of(date, startTime);
        LocalDateTime end = start.plusMinutes(durationMinutes);

        if (start.isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Cannot publish an availability slot in the past.");
        }

        if (availabilityRepository.hasOverlappingSlot(instructorId, start, end)) {
            throw new IllegalArgumentException("You already have an availability slot overlapping this time.");
        }

        if (sessionRepository.hasOverlappingSessionForInstructor(instructorId, start, end)) {
            throw new IllegalArgumentException("You already have a scheduled session during this time.");
        }

        AvailabilitySlot slot = new AvailabilitySlot();
        slot.setInstructorId(instructorId);
        slot.setStartDateTime(start);
        slot.setEndDateTime(end);
        slot.setIsBooked(false);
        slot.setNotes(notes != null && !notes.isBlank() ? notes.trim() : null);

        return availabilityRepository.save(slot);
    }

    @Transactional
    public void deleteAvailabilitySlot(Integer slotId, Integer instructorId) {
        AvailabilitySlot slot = availabilityRepository.findById(slotId);
        if (slot == null || !slot.getInstructorId().equals(instructorId)) {
            throw new IllegalArgumentException("Availability slot not found.");
        }
        if (Boolean.TRUE.equals(slot.getIsBooked())) {
            throw new IllegalArgumentException("Cannot delete a booked slot. Cancel the session first.");
        }
        availabilityRepository.delete(slotId);
    }

    @Transactional
    public Integer bookSlot(Integer slotId, Integer traineeId) {
        AvailabilitySlot slot = availabilityRepository.findById(slotId);
        if (slot == null) {
            throw new IllegalArgumentException("Selected time slot no longer exists.");
        }
        if (Boolean.TRUE.equals(slot.getIsBooked())) {
            throw new IllegalArgumentException("This time slot has already been booked by another trainee.");
        }
        if (slot.getStartDateTime().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Cannot book a slot that has already started.");
        }

        Trainee trainee = traineeRepository.findById(traineeId);
        if (trainee == null) {
            throw new IllegalArgumentException("Trainee profile not found.");
        }

        if (sessionRepository.hasOverlappingSessionForTrainee(traineeId, slot.getStartDateTime(), slot.getEndDateTime())) {
            throw new IllegalArgumentException("You already have another session scheduled during this time.");
        }

        if (sessionRepository.hasOverlappingSessionForInstructor(slot.getInstructorId(), slot.getStartDateTime(), slot.getEndDateTime())) {
            throw new IllegalArgumentException("The instructor is no longer available during this time.");
        }

        // If this trainee previously cancelled the exact same slot, reactivate that session
        // instead of leaving a duplicate Cancelled row in My Sessions
        Session previouslyCancelled = sessionRepository.findCancelledPracticalSession(
                traineeId, slot.getInstructorId(), slot.getStartDateTime(), slot.getEndDateTime());

        Integer sessionId;
        if (previouslyCancelled != null) {
            previouslyCancelled.setStatus("Scheduled");
            sessionRepository.update(previouslyCancelled);
            sessionId = previouslyCancelled.getSessionId();
        } else {
            Session session = new Session();
            session.setSessionType("Practical");
            session.setStartDateTime(slot.getStartDateTime());
            session.setEndDateTime(slot.getEndDateTime());
            session.setStatus("Scheduled");
            session.setInstructorId(slot.getInstructorId());
            session.setTraineeId(traineeId);
            sessionId = sessionRepository.save(session);
        }

        int updated = availabilityRepository.markAsBooked(slotId, sessionId);
        if (updated == 0) {
            throw new IllegalStateException("This slot was just booked by someone else. Please pick another slot.");
        }

        return sessionId;
    }

    @Transactional
    public void cancelSessionByTrainee(Integer sessionId, Integer traineeId) {
        Session session = sessionRepository.findById(sessionId);
        if (session == null || !traineeId.equals(session.getTraineeId())) {
            throw new IllegalArgumentException("Session not found or does not belong to you.");
        }
        if (!session.isPractical()) {
            throw new IllegalArgumentException("Only practical sessions can be cancelled by trainees.");
        }
        if (!session.isScheduled()) {
            throw new IllegalArgumentException("Only scheduled sessions can be cancelled.");
        }
        if (session.isPast()) {
            throw new IllegalArgumentException("Cannot cancel a session that has already started.");
        }

        session.setStatus("Cancelled");
        sessionRepository.update(session);
        availabilityRepository.releaseSlotBySessionId(sessionId);
    }

    @Transactional
    public Integer createDirectSessionByInstructor(Integer instructorId, Integer traineeId,
                                                   LocalDate date, LocalTime startTime, int durationMinutes) {
        if (traineeId == null || date == null || startTime == null) {
            throw new IllegalArgumentException("Trainee, date, and start time are required.");
        }
        if (durationMinutes < 30 || durationMinutes > 240) {
            throw new IllegalArgumentException("Duration must be between 30 and 240 minutes.");
        }

        Instructor instructor = instructorRepository.findById(instructorId);
        Trainee trainee = traineeRepository.findById(traineeId);
        if (instructor == null || trainee == null) {
            throw new IllegalArgumentException("Invalid instructor or trainee.");
        }

        LocalDateTime start = LocalDateTime.of(date, startTime);
        LocalDateTime end = start.plusMinutes(durationMinutes);

        if (start.isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Cannot schedule a session in the past.");
        }
        if (sessionRepository.hasOverlappingSessionForInstructor(instructorId, start, end)) {
            throw new IllegalArgumentException("You already have a session scheduled during this time.");
        }
        if (sessionRepository.hasOverlappingSessionForTrainee(traineeId, start, end)) {
            throw new IllegalArgumentException("This trainee already has a session scheduled during this time.");
        }

        Session session = new Session();
        session.setSessionType("Practical");
        session.setStartDateTime(start);
        session.setEndDateTime(end);
        session.setStatus("Scheduled");
        session.setInstructorId(instructorId);
        session.setTraineeId(traineeId);

        Integer sessionId = sessionRepository.save(session);
        availabilityRepository.markOverlappingSlotsAsBooked(instructorId, start, end, sessionId);
        return sessionId;
    }

    @Transactional
    public void cancelSessionByInstructor(Integer sessionId, Integer instructorId) {
        Session session = sessionRepository.findById(sessionId);
        if (session == null || !instructorId.equals(session.getInstructorId())) {
            throw new IllegalArgumentException("Session not found or does not belong to you.");
        }
        if (!session.isScheduled()) {
            throw new IllegalArgumentException("Only scheduled sessions can be cancelled.");
        }

        session.setStatus("Cancelled");
        sessionRepository.update(session);
        availabilityRepository.releaseSlotBySessionId(sessionId);
    }

    @Transactional
    public void completeSessionByInstructor(Integer sessionId, Integer instructorId, String feedback) {
        Session session = sessionRepository.findById(sessionId);
        if (session == null || !instructorId.equals(session.getInstructorId())) {
            throw new IllegalArgumentException("Session not found or does not belong to you.");
        }
        if (session.isCancelled()) {
            throw new IllegalArgumentException("Cannot complete a cancelled session.");
        }

        session.setStatus("Completed");
        if (feedback != null && !feedback.isBlank()) {
            session.setInstructorFeedback(feedback.trim());
        }
        sessionRepository.update(session);
    }

    @Transactional
    public void saveFeedbackByInstructor(Integer sessionId, Integer instructorId, String feedback) {
        Session session = sessionRepository.findById(sessionId);
        if (session == null || !instructorId.equals(session.getInstructorId())) {
            throw new IllegalArgumentException("Session not found or does not belong to you.");
        }
        if (!session.isCompleted()) {
            throw new IllegalArgumentException("Feedback can only be added to completed sessions.");
        }

        session.setInstructorFeedback(feedback != null ? feedback.trim() : null);
        sessionRepository.update(session);
    }
}
