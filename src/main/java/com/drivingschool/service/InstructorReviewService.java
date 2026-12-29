package com.drivingschool.service;

import com.drivingschool.model.Instructor;
import com.drivingschool.model.InstructorChangeRequest;
import com.drivingschool.model.InstructorReview;
import com.drivingschool.model.Trainee;
import com.drivingschool.repository.InstructorChangeRequestRepository;
import com.drivingschool.repository.InstructorRepository;
import com.drivingschool.repository.InstructorReviewRepository;
import com.drivingschool.repository.SessionRepository;
import com.drivingschool.repository.TraineeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * Service handling instructor directory, ratings, trainee reviews,
 * and admin-approved instructor change requests.
 */
@Service
public class InstructorReviewService {

    private final InstructorRepository instructorRepository;
    private final InstructorReviewRepository reviewRepository;
    private final TraineeRepository traineeRepository;
    private final SessionRepository sessionRepository;
    private final InstructorChangeRequestRepository changeRequestRepository;

    public InstructorReviewService(InstructorRepository instructorRepository,
                                   InstructorReviewRepository reviewRepository,
                                   TraineeRepository traineeRepository,
                                   SessionRepository sessionRepository,
                                   InstructorChangeRequestRepository changeRequestRepository) {
        this.instructorRepository = instructorRepository;
        this.reviewRepository = reviewRepository;
        this.traineeRepository = traineeRepository;
        this.sessionRepository = sessionRepository;
        this.changeRequestRepository = changeRequestRepository;
    }

    public List<Instructor> getDirectoryInstructors(String transmission, String sortBy) {
        List<Instructor> instructors = instructorRepository.findAllWithRatingsAndCar();

        if (transmission != null && !transmission.isBlank() && !"ALL".equalsIgnoreCase(transmission)) {
            instructors = instructors.stream()
                    .filter(i -> transmission.equalsIgnoreCase(i.getTransmissionType()))
                    .toList();
        }

        Comparator<Instructor> comparator = switch (sortBy != null ? sortBy : "rating") {
            case "reviews" -> Comparator
                    .comparing((Instructor i) -> i.getReviewCount() != null ? i.getReviewCount() : 0, Comparator.reverseOrder())
                    .thenComparing(i -> i.getAverageRating() != null ? i.getAverageRating() : 0.0, Comparator.reverseOrder());
            case "experience" -> Comparator
                    .comparingInt(Instructor::getYearsOfExperience).reversed()
                    .thenComparing(i -> i.getAverageRating() != null ? i.getAverageRating() : 0.0, Comparator.reverseOrder());
            case "availability" -> Comparator
                    .comparing((Instructor i) -> i.getOpenSlotsCount() != null ? i.getOpenSlotsCount() : 0, Comparator.reverseOrder())
                    .thenComparing(i -> i.getAverageRating() != null ? i.getAverageRating() : 0.0, Comparator.reverseOrder());
            default -> Comparator
                    .comparing((Instructor i) -> i.getAverageRating() != null ? i.getAverageRating() : 0.0, Comparator.reverseOrder())
                    .thenComparing(i -> i.getReviewCount() != null ? i.getReviewCount() : 0, Comparator.reverseOrder());
        };

        return instructors.stream().sorted(comparator).toList();
    }

    public Instructor getInstructorProfile(Integer instructorId) {
        return instructorRepository.findByIdWithRatingsAndCar(instructorId);
    }

    public List<InstructorReview> getReviewsForInstructor(Integer instructorId) {
        return reviewRepository.findByInstructorId(instructorId);
    }

    public InstructorReview getReviewByTrainee(Integer instructorId, Integer traineeId) {
        return reviewRepository.findByInstructorAndTrainee(instructorId, traineeId);
    }

    public boolean canTraineeReviewInstructor(Trainee trainee, Integer instructorId) {
        if (trainee == null || instructorId == null) {
            return false;
        }
        if (instructorId.equals(trainee.getAssignedInstructorId())) {
            return true;
        }
        return sessionRepository.hasTraineeHadSessionWithInstructor(trainee.getTraineeId(), instructorId);
    }

    @Transactional
    public void submitReview(Trainee trainee, Integer instructorId, Integer rating, String comment) {
        Instructor instructor = instructorRepository.findById(instructorId);
        if (instructor == null) {
            throw new IllegalArgumentException("Instructor not found.");
        }
        if (!canTraineeReviewInstructor(trainee, instructorId)) {
            throw new IllegalArgumentException("You can only review your assigned instructor or an instructor you have taken lessons with.");
        }
        if (rating == null || rating < 1 || rating > 5) {
            throw new IllegalArgumentException("Rating must be between 1 and 5 stars.");
        }
        String trimmedComment = comment != null ? comment.trim() : "";
        if (trimmedComment.length() > 500) {
            throw new IllegalArgumentException("Review comment must be 500 characters or fewer.");
        }

        reviewRepository.saveOrUpdate(instructorId, trainee.getTraineeId(), rating, trimmedComment);
    }

    /**
     * Trainees cannot reassign instructors directly; they submit a change request for Admin approval.
     */
    @Transactional
    public InstructorChangeRequest requestInstructorChange(Trainee trainee, Integer requestedInstructorId, String reason) {
        Instructor requested = instructorRepository.findById(requestedInstructorId);
        if (requested == null) {
            throw new IllegalArgumentException("Requested instructor not found.");
        }
        if (requestedInstructorId.equals(trainee.getAssignedInstructorId())) {
            throw new IllegalArgumentException(requested.getFullName() + " is already your assigned instructor.");
        }

        InstructorChangeRequest existingPending = changeRequestRepository.findPendingByTraineeId(trainee.getTraineeId());
        if (existingPending != null) {
            throw new IllegalStateException("You already have a pending instructor change request for "
                    + existingPending.getRequestedInstructorName() + " awaiting Admin approval.");
        }

        String trimmedReason = (reason != null && !reason.isBlank()) ? reason.trim() : "Requested via Instructor Directory";
        if (trimmedReason.length() > 300) {
            trimmedReason = trimmedReason.substring(0, 300);
        }

        InstructorChangeRequest req = new InstructorChangeRequest();
        req.setTraineeId(trainee.getTraineeId());
        req.setCurrentInstructorId(trainee.getAssignedInstructorId());
        req.setRequestedInstructorId(requestedInstructorId);
        req.setReason(trimmedReason);

        Integer id = changeRequestRepository.save(req);
        return changeRequestRepository.findById(id);
    }

    public InstructorChangeRequest getPendingRequestForTrainee(Integer traineeId) {
        return changeRequestRepository.findPendingByTraineeId(traineeId);
    }

    public List<InstructorChangeRequest> getPendingChangeRequests() {
        return changeRequestRepository.findPendingRequests();
    }

    public int countPendingChangeRequests() {
        return changeRequestRepository.countPending();
    }

    @Transactional
    public InstructorChangeRequest approveInstructorChangeRequest(Integer requestId) {
        InstructorChangeRequest req = changeRequestRepository.findById(requestId);
        if (req == null) {
            throw new IllegalArgumentException("Instructor change request not found.");
        }
        if (!"PENDING".equals(req.getStatus())) {
            throw new IllegalStateException("This request has already been processed.");
        }

        traineeRepository.updateAssignedInstructor(req.getTraineeId(), req.getRequestedInstructorId());
        changeRequestRepository.updateStatus(requestId, "APPROVED");
        req.setStatus("APPROVED");
        return req;
    }

    @Transactional
    public InstructorChangeRequest rejectInstructorChangeRequest(Integer requestId) {
        InstructorChangeRequest req = changeRequestRepository.findById(requestId);
        if (req == null) {
            throw new IllegalArgumentException("Instructor change request not found.");
        }
        if (!"PENDING".equals(req.getStatus())) {
            throw new IllegalStateException("This request has already been processed.");
        }

        changeRequestRepository.updateStatus(requestId, "REJECTED");
        req.setStatus("REJECTED");
        return req;
    }
}
