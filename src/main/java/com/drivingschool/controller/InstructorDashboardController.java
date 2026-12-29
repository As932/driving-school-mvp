package com.drivingschool.controller;

import com.drivingschool.model.*;
import com.drivingschool.repository.AppUserRepository;
import com.drivingschool.repository.InstructorRepository;
import com.drivingschool.repository.SessionRepository;
import com.drivingschool.repository.TraineeRepository;
import com.drivingschool.service.BookingService;
import com.drivingschool.service.InstructorReviewService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Instructor Dashboard Controller
 * Handles instructor dashboard, self-service availability management,
 * session management (complete, cancel, feedback), and reviews.
 */
@Controller
@RequestMapping("/instructor")
public class InstructorDashboardController {

    private final InstructorRepository instructorRepository;
    private final SessionRepository sessionRepository;
    private final TraineeRepository traineeRepository;
    private final AppUserRepository appUserRepository;
    private final BookingService bookingService;
    private final InstructorReviewService reviewService;

    public InstructorDashboardController(InstructorRepository instructorRepository,
                                         SessionRepository sessionRepository,
                                         TraineeRepository traineeRepository,
                                         AppUserRepository appUserRepository,
                                         BookingService bookingService,
                                         InstructorReviewService reviewService) {
        this.instructorRepository = instructorRepository;
        this.sessionRepository = sessionRepository;
        this.traineeRepository = traineeRepository;
        this.appUserRepository = appUserRepository;
        this.bookingService = bookingService;
        this.reviewService = reviewService;
    }

    private Instructor findInstructorByUsername(String username) {
        AppUser appUser = appUserRepository.findByUsername(username);
        if (appUser == null) {
            return null;
        }
        Integer userId = appUser.getUserId();
        return instructorRepository.findAllWithRatingsAndCar().stream()
                .filter(i -> i.getUserId() != null && i.getUserId().equals(userId))
                .findFirst()
                .orElse(null);
    }

    /**
     * Main instructor dashboard
     * URL: GET /instructor/dashboard
     */
    @GetMapping("/dashboard")
    public String dashboard(Authentication authentication, Model model) {
        String username = authentication.getName();
        Instructor instructor = findInstructorByUsername(username);
        if (instructor == null) {
            model.addAttribute("errorMessage", "Instructor profile not found");
            return "error";
        }

        List<Session> allSessions = sessionRepository.findByInstructorId(instructor.getInstructorId());

        List<Session> upcomingSessions = allSessions.stream()
                .filter(Session::isScheduled)
                .filter(Session::isUpcoming)
                .sorted((s1, s2) -> s1.getStartDateTime().compareTo(s2.getStartDateTime()))
                .limit(5)
                .toList();

        List<Session> allCompleted = allSessions.stream()
                .filter(Session::isCompleted)
                .sorted((s1, s2) -> s2.getEndDateTime().compareTo(s1.getEndDateTime()))
                .toList();

        List<Session> completedSessions = allCompleted.stream().limit(5).toList();
        List<Trainee> assignedTrainees = traineeRepository.findByInstructorId(instructor.getInstructorId());
        List<InstructorReview> recentReviews = reviewService.getReviewsForInstructor(instructor.getInstructorId())
                .stream().limit(3).toList();

        Map<String, Object> stats = new HashMap<>();
        long nonCancelled = allSessions.stream().filter(s -> !s.isCancelled()).count();
        stats.put("totalSessions", (int) nonCancelled);
        stats.put("upcomingSessions", upcomingSessions.size());
        stats.put("completedSessions", allCompleted.size());
        stats.put("assignedTrainees", assignedTrainees.size());
        stats.put("openSlots", instructor.getOpenSlotsCount() != null ? instructor.getOpenSlotsCount() : 0);
        stats.put("averageRating", instructor.getAverageRating() != null ? instructor.getAverageRating() : 0.0);
        stats.put("reviewCount", instructor.getReviewCount() != null ? instructor.getReviewCount() : 0);

        double totalHours = allCompleted.stream()
                .mapToDouble(Session::getDurationHours)
                .sum();
        stats.put("totalHours", totalHours);

        model.addAttribute("instructor", instructor);
        model.addAttribute("upcomingSessions", upcomingSessions);
        model.addAttribute("completedSessions", completedSessions);
        model.addAttribute("assignedTrainees", assignedTrainees);
        model.addAttribute("recentReviews", recentReviews);
        model.addAttribute("stats", stats);
        model.addAttribute("username", username);

        return "instructor/dashboard";
    }

    /**
     * Self-Service Availability Slot Management
     * URL: GET /instructor/availability
     */
    @GetMapping("/availability")
    public String availability(Authentication authentication, Model model) {
        String username = authentication.getName();
        Instructor instructor = findInstructorByUsername(username);
        if (instructor == null) {
            model.addAttribute("errorMessage", "Instructor profile not found");
            return "error";
        }

        List<AvailabilitySlot> slots = bookingService.getInstructorSlots(instructor.getInstructorId());
        long openCount = slots.stream().filter(s -> !Boolean.TRUE.equals(s.getIsBooked())).count();
        long bookedCount = slots.stream().filter(s -> Boolean.TRUE.equals(s.getIsBooked())).count();

        model.addAttribute("instructor", instructor);
        model.addAttribute("slots", slots);
        model.addAttribute("openCount", openCount);
        model.addAttribute("bookedCount", bookedCount);
        model.addAttribute("defaultDate", LocalDate.now().plusDays(1));
        model.addAttribute("username", username);

        return "instructor/availability";
    }

    /**
     * Publish a new availability slot
     * URL: POST /instructor/availability/add
     */
    @PostMapping("/availability/add")
    public String addAvailabilitySlot(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
                                      @RequestParam(defaultValue = "90") int durationMinutes,
                                      @RequestParam(required = false) String notes,
                                      Authentication authentication,
                                      RedirectAttributes redirectAttributes) {
        Instructor instructor = findInstructorByUsername(authentication.getName());
        if (instructor == null) {
            return "redirect:/login";
        }

        try {
            bookingService.createAvailabilitySlot(instructor.getInstructorId(), date, startTime, durationMinutes, notes);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Availability slot published! Trainees can now book this time.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/instructor/availability";
    }

    /**
     * Delete an unbooked availability slot
     * URL: POST /instructor/availability/{slotId}/delete
     */
    @PostMapping("/availability/{slotId}/delete")
    public String deleteAvailabilitySlot(@PathVariable Integer slotId,
                                         Authentication authentication,
                                         RedirectAttributes redirectAttributes) {
        Instructor instructor = findInstructorByUsername(authentication.getName());
        if (instructor == null) {
            return "redirect:/login";
        }

        try {
            bookingService.deleteAvailabilitySlot(slotId, instructor.getInstructorId());
            redirectAttributes.addFlashAttribute("successMessage", "Availability slot removed.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/instructor/availability";
    }

    /**
     * My schedule - all sessions for this instructor with full management controls
     * URL: GET /instructor/schedule
     */
    @GetMapping("/schedule")
    public String schedule(Authentication authentication, Model model) {
        String username = authentication.getName();
        Instructor instructor = findInstructorByUsername(username);
        if (instructor == null) {
            model.addAttribute("errorMessage", "Instructor profile not found");
            return "error";
        }

        List<Session> sessions = sessionRepository.findByInstructorId(instructor.getInstructorId());
        List<Trainee> assignedTrainees = traineeRepository.findByInstructorId(instructor.getInstructorId());

        model.addAttribute("instructor", instructor);
        model.addAttribute("sessions", sessions);
        model.addAttribute("assignedTrainees", assignedTrainees);
        model.addAttribute("defaultDate", LocalDate.now().plusDays(1));
        model.addAttribute("username", username);

        return "instructor/schedule";
    }

    /**
     * Directly schedule a practical session with an assigned trainee
     * URL: POST /instructor/schedule/add
     */
    @PostMapping("/schedule/add")
    public String scheduleDirectSession(@RequestParam Integer traineeId,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
                                        @RequestParam(defaultValue = "90") int durationMinutes,
                                        Authentication authentication,
                                        RedirectAttributes redirectAttributes) {
        Instructor instructor = findInstructorByUsername(authentication.getName());
        if (instructor == null) {
            return "redirect:/login";
        }

        try {
            bookingService.createDirectSessionByInstructor(instructor.getInstructorId(), traineeId, date, startTime, durationMinutes);
            redirectAttributes.addFlashAttribute("successMessage", "Practical lesson scheduled successfully!");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/instructor/schedule";
    }

    /**
     * Mark a session as Completed (with optional feedback)
     * URL: POST /instructor/schedule/{sessionId}/complete
     */
    @PostMapping("/schedule/{sessionId}/complete")
    public String completeSession(@PathVariable Integer sessionId,
                                  @RequestParam(required = false) String feedback,
                                  Authentication authentication,
                                  RedirectAttributes redirectAttributes) {
        Instructor instructor = findInstructorByUsername(authentication.getName());
        if (instructor == null) {
            return "redirect:/login";
        }

        try {
            bookingService.completeSessionByInstructor(sessionId, instructor.getInstructorId(), feedback);
            redirectAttributes.addFlashAttribute("successMessage", "Session marked as completed.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/instructor/schedule";
    }

    /**
     * Add or update feedback on a completed session
     * URL: POST /instructor/schedule/{sessionId}/feedback
     */
    @PostMapping("/schedule/{sessionId}/feedback")
    public String saveFeedback(@PathVariable Integer sessionId,
                               @RequestParam String feedback,
                               Authentication authentication,
                               RedirectAttributes redirectAttributes) {
        Instructor instructor = findInstructorByUsername(authentication.getName());
        if (instructor == null) {
            return "redirect:/login";
        }

        try {
            bookingService.saveFeedbackByInstructor(sessionId, instructor.getInstructorId(), feedback);
            redirectAttributes.addFlashAttribute("successMessage", "Feedback saved.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/instructor/schedule";
    }

    /**
     * Cancel a scheduled session (releases slot back to calendar)
     * URL: POST /instructor/schedule/{sessionId}/cancel
     */
    @PostMapping("/schedule/{sessionId}/cancel")
    public String cancelSession(@PathVariable Integer sessionId,
                                Authentication authentication,
                                RedirectAttributes redirectAttributes) {
        Instructor instructor = findInstructorByUsername(authentication.getName());
        if (instructor == null) {
            return "redirect:/login";
        }

        try {
            bookingService.cancelSessionByInstructor(sessionId, instructor.getInstructorId());
            redirectAttributes.addFlashAttribute("successMessage",
                    "Session cancelled and availability slot released.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/instructor/schedule";
    }

    /**
     * My Reviews & Rating Profile
     * URL: GET /instructor/reviews
     */
    @GetMapping("/reviews")
    public String reviews(Authentication authentication, Model model) {
        String username = authentication.getName();
        Instructor instructor = findInstructorByUsername(username);
        if (instructor == null) {
            model.addAttribute("errorMessage", "Instructor profile not found");
            return "error";
        }

        List<InstructorReview> reviews = reviewService.getReviewsForInstructor(instructor.getInstructorId());

        Map<Integer, Long> ratingBreakdown = new LinkedHashMap<>();
        for (int star = 5; star >= 1; star--) {
            final int s = star;
            long count = reviews.stream().filter(r -> r.getRating() != null && r.getRating() == s).count();
            ratingBreakdown.put(star, count);
        }

        model.addAttribute("instructor", instructor);
        model.addAttribute("reviews", reviews);
        model.addAttribute("ratingBreakdown", ratingBreakdown);
        model.addAttribute("username", username);

        return "instructor/reviews";
    }

    /**
     * My trainees - all assigned trainees
     * URL: GET /instructor/trainees
     */
    @GetMapping("/trainees")
    public String trainees(Authentication authentication, Model model) {
        String username = authentication.getName();
        Instructor instructor = findInstructorByUsername(username);
        if (instructor == null) {
            model.addAttribute("errorMessage", "Instructor profile not found");
            return "error";
        }

        List<Trainee> trainees = traineeRepository.findByInstructorId(instructor.getInstructorId());

        model.addAttribute("instructor", instructor);
        model.addAttribute("trainees", trainees);
        model.addAttribute("username", username);

        return "instructor/trainees";
    }
}
