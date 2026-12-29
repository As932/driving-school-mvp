package com.drivingschool.controller;

import com.drivingschool.model.*;
import com.drivingschool.repository.*;
import com.drivingschool.service.BookingService;
import com.drivingschool.service.DrpcivExamSyncService;
import com.drivingschool.service.InstructorReviewService;
import com.drivingschool.service.SaaSRevenueService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Trainee dashboard controller
 * Handles trainee-specific views, self-service lesson booking,
 * and transparent instructor selection & reviews.
 */
@Controller
@RequestMapping("/trainee")
public class TraineeDashboardController {

    private final TraineeRepository traineeRepository;
    private final SessionRepository sessionRepository;
    private final PaymentRepository paymentRepository;
    private final ExamRepository examRepository;
    private final AppUserRepository appUserRepository;
    private final BookingService bookingService;
    private final InstructorReviewService reviewService;
    private final DrpcivExamSyncService drpcivSyncService;
    private final SaaSRevenueService saasRevenueService;

    public TraineeDashboardController(TraineeRepository traineeRepository,
                                      SessionRepository sessionRepository,
                                      PaymentRepository paymentRepository,
                                      ExamRepository examRepository,
                                      AppUserRepository appUserRepository,
                                      BookingService bookingService,
                                      InstructorReviewService reviewService,
                                      DrpcivExamSyncService drpcivSyncService,
                                      SaaSRevenueService saasRevenueService) {
        this.traineeRepository = traineeRepository;
        this.sessionRepository = sessionRepository;
        this.paymentRepository = paymentRepository;
        this.examRepository = examRepository;
        this.appUserRepository = appUserRepository;
        this.bookingService = bookingService;
        this.reviewService = reviewService;
        this.drpcivSyncService = drpcivSyncService;
        this.saasRevenueService = saasRevenueService;
    }

    private Trainee findTraineeByUsername(String username) {
        AppUser appUser = appUserRepository.findByUsername(username);
        if (appUser == null) {
            return null;
        }
        Integer userId = appUser.getUserId();
        return traineeRepository.findAll().stream()
                .filter(t -> t.getUserId() != null && t.getUserId().equals(userId))
                .findFirst()
                .orElse(null);
    }

    /**
     * Main trainee dashboard
     * URL: GET /trainee/dashboard
     */
    @GetMapping("/dashboard")
    public String dashboard(Authentication authentication, Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        List<Session> allSessions = sessionRepository.findByTraineeId(trainee.getTraineeId());

        List<Session> upcomingSessions = allSessions.stream()
                .filter(Session::isScheduled)
                .filter(Session::isUpcoming)
                .sorted((s1, s2) -> s1.getStartDateTime().compareTo(s2.getStartDateTime()))
                .limit(5)
                .toList();

        List<Session> sessionsWithFeedback = allSessions.stream()
                .filter(Session::isCompleted)
                .filter(s -> s.getInstructorFeedback() != null && !s.getInstructorFeedback().isEmpty())
                .sorted((s1, s2) -> s2.getEndDateTime().compareTo(s1.getEndDateTime()))
                .limit(5)
                .toList();

        List<Payment> payments = paymentRepository.findByTraineeId(trainee.getTraineeId());
        List<Payment> recentPayments = payments.stream()
                .sorted((p1, p2) -> p2.getPaymentDate().compareTo(p1.getPaymentDate()))
                .limit(3)
                .toList();

        List<Exam> exams = examRepository.findByTraineeId(trainee.getTraineeId());
        List<Exam> upcomingExams = exams.stream()
                .filter(Exam::isUpcoming)
                .sorted((e1, e2) -> e1.getScheduledDate().compareTo(e2.getScheduledDate()))
                .toList();

        Map<String, Object> stats = new HashMap<>();
        long nonCancelledSessions = allSessions.stream().filter(s -> !s.isCancelled()).count();
        long completedSessionsCount = allSessions.stream().filter(Session::isCompleted).count();

        stats.put("totalSessions", (int) nonCancelledSessions);
        stats.put("completedSessions", (int) completedSessionsCount);
        stats.put("upcomingSessions", upcomingSessions.size());

        double hoursCompleted = allSessions.stream()
                .filter(Session::isCompleted)
                .filter(Session::isPractical)
                .mapToDouble(Session::getDurationHours)
                .sum();
        stats.put("hoursCompleted", hoursCompleted);

        double requiredHours = 30.0;
        double progressPercentage = Math.min((hoursCompleted / requiredHours) * 100, 100);
        stats.put("requiredHours", requiredHours);
        stats.put("progressPercentage", (int) progressPercentage);
        stats.put("hoursRemaining", Math.max(requiredHours - hoursCompleted, 0));

        BigDecimal totalPaidBD = payments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        double totalPaid = totalPaidBD.doubleValue();
        double totalCost = 4000.0;
        double balance = totalCost - totalPaid;
        stats.put("totalPaid", totalPaid);
        stats.put("totalCost", totalCost);
        stats.put("balance", Math.max(balance, 0));

        long passedExams = exams.stream()
                .filter(e -> "Passed".equals(e.getStatus()) || "Completed".equals(e.getStatus()))
                .count();
        stats.put("totalExams", exams.size());
        stats.put("passedExams", (int) passedExams);
        stats.put("upcomingExams", upcomingExams.size());

        Instructor assignedInstructor = reviewService.getInstructorProfile(trainee.getAssignedInstructorId());

        model.addAttribute("trainee", trainee);
        model.addAttribute("assignedInstructor", assignedInstructor);
        model.addAttribute("upcomingSessions", upcomingSessions);
        model.addAttribute("sessionsWithFeedback", sessionsWithFeedback);
        model.addAttribute("recentPayments", recentPayments);
        model.addAttribute("upcomingExams", upcomingExams);
        model.addAttribute("stats", stats);
        model.addAttribute("username", username);

        return "trainee/dashboard";
    }

    /**
     * My sessions - all sessions for this trainee (with self-service cancel for upcoming practical sessions)
     * URL: GET /trainee/sessions
     */
    @GetMapping("/sessions")
    public String sessions(Authentication authentication, Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        List<Session> sessions = sessionRepository.findByTraineeId(trainee.getTraineeId());

        model.addAttribute("trainee", trainee);
        model.addAttribute("sessions", sessions);
        model.addAttribute("username", username);

        return "trainee/sessions";
    }

    /**
     * Self-Service Booking - view and book available slots
     * URL: GET /trainee/book
     */
    @GetMapping("/book")
    public String showBookingPage(@RequestParam(required = false, defaultValue = "assigned") String scope,
                                  Authentication authentication,
                                  Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        Instructor assignedInstructor = reviewService.getInstructorProfile(trainee.getAssignedInstructorId());
        List<AvailabilitySlot> availableSlots = "all".equalsIgnoreCase(scope)
                ? bookingService.getAllAvailableSlots()
                : bookingService.getAvailableSlotsForInstructor(trainee.getAssignedInstructorId());

        List<Session> upcomingSessions = sessionRepository.findByTraineeId(trainee.getTraineeId()).stream()
                .filter(Session::isScheduled)
                .filter(Session::isUpcoming)
                .sorted((s1, s2) -> s1.getStartDateTime().compareTo(s2.getStartDateTime()))
                .toList();

        model.addAttribute("trainee", trainee);
        model.addAttribute("assignedInstructor", assignedInstructor);
        model.addAttribute("availableSlots", availableSlots);
        model.addAttribute("upcomingSessions", upcomingSessions);
        model.addAttribute("scope", scope);
        model.addAttribute("username", username);

        return "trainee/book-session";
    }

    /**
     * Book an available time slot
     * URL: POST /trainee/book/{slotId}
     */
    @PostMapping("/book/{slotId}")
    public String bookSlot(@PathVariable Integer slotId,
                           @RequestParam(required = false, defaultValue = "assigned") String scope,
                           Authentication authentication,
                           RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            bookingService.bookSlot(slotId, trainee.getTraineeId());
            redirectAttributes.addFlashAttribute("successMessage",
                    "Lesson booked successfully! You can view or manage it under My Sessions.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/trainee/book?scope=" + scope;
    }

    /**
     * Cancel an upcoming practical session (releases the slot for others)
     * URL: POST /trainee/sessions/{sessionId}/cancel
     */
    @PostMapping("/sessions/{sessionId}/cancel")
    public String cancelSession(@PathVariable Integer sessionId,
                                @RequestParam(required = false, defaultValue = "/trainee/sessions") String redirectTo,
                                Authentication authentication,
                                RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            bookingService.cancelSessionByTrainee(sessionId, trainee.getTraineeId());
            redirectAttributes.addFlashAttribute("successMessage",
                    "Session cancelled. The time slot has been released back to the instructor's calendar.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        String safeRedirect = (redirectTo != null && redirectTo.startsWith("/trainee/")) ? redirectTo : "/trainee/sessions";
        return "redirect:" + safeRedirect;
    }

    /**
     * Transparent Instructor Directory ranked by reviews
     * URL: GET /trainee/instructors
     */
    @GetMapping("/instructors")
    public String instructorDirectory(@RequestParam(required = false, defaultValue = "ALL") String transmission,
                                      @RequestParam(required = false, defaultValue = "rating") String sort,
                                      Authentication authentication,
                                      Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        List<Instructor> instructors = reviewService.getDirectoryInstructors(transmission, sort);
        InstructorChangeRequest pendingRequest = reviewService.getPendingRequestForTrainee(trainee.getTraineeId());

        model.addAttribute("trainee", trainee);
        model.addAttribute("instructors", instructors);
        model.addAttribute("pendingRequest", pendingRequest);
        model.addAttribute("selectedTransmission", transmission);
        model.addAttribute("selectedSort", sort);
        model.addAttribute("username", username);

        return "trainee/instructors";
    }

    /**
     * Instructor Profile, Reviews & Selection
     * URL: GET /trainee/instructors/{id}
     */
    @GetMapping("/instructors/{id}")
    public String instructorProfile(@PathVariable Integer id,
                                    Authentication authentication,
                                    Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        Instructor instructor = reviewService.getInstructorProfile(id);
        if (instructor == null) {
            return "redirect:/trainee/instructors";
        }

        List<InstructorReview> reviews = reviewService.getReviewsForInstructor(id);
        InstructorReview myReview = reviewService.getReviewByTrainee(id, trainee.getTraineeId());
        boolean canReview = reviewService.canTraineeReviewInstructor(trainee, id);
        boolean isAssigned = id.equals(trainee.getAssignedInstructorId());
        List<AvailabilitySlot> openSlots = bookingService.getAvailableSlotsForInstructor(id);
        InstructorChangeRequest pendingRequest = reviewService.getPendingRequestForTrainee(trainee.getTraineeId());

        model.addAttribute("trainee", trainee);
        model.addAttribute("instructor", instructor);
        model.addAttribute("reviews", reviews);
        model.addAttribute("myReview", myReview);
        model.addAttribute("canReview", canReview);
        model.addAttribute("isAssigned", isAssigned);
        model.addAttribute("openSlots", openSlots);
        model.addAttribute("pendingRequest", pendingRequest);
        model.addAttribute("username", username);

        return "trainee/instructor-profile";
    }

    /**
     * Request an instructor change (submitted to Admin for approval; trainees cannot reassign directly)
     * URL: POST /trainee/instructors/{id}/request-change
     */
    @PostMapping("/instructors/{id}/request-change")
    public String requestInstructorChange(@PathVariable Integer id,
                                          @RequestParam(required = false) String reason,
                                          @RequestParam(required = false, defaultValue = "/trainee/instructors") String redirectTo,
                                          Authentication authentication,
                                          RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            InstructorChangeRequest req = reviewService.requestInstructorChange(trainee, id, reason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Change request sent to Admin for " + req.getRequestedInstructorName()
                            + ". Only an administrator can approve and reassign your instructor.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        String safeRedirect = (redirectTo != null && redirectTo.startsWith("/trainee/")) ? redirectTo : "/trainee/instructors";
        return "redirect:" + safeRedirect;
    }

    /**
     * Submit or update a trainee's review for an instructor
     * URL: POST /trainee/instructors/{id}/review
     */
    @PostMapping("/instructors/{id}/review")
    public String submitReview(@PathVariable Integer id,
                               @RequestParam Integer rating,
                               @RequestParam(required = false) String comment,
                               Authentication authentication,
                               RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            reviewService.submitReview(trainee, id, rating, comment);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Thank you! Your review has been published.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/trainee/instructors/" + id;
    }

    /**
     * My payments - all payments for this trainee
     * URL: GET /trainee/payments
     */
    @GetMapping("/payments")
    public String payments(Authentication authentication, Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        List<Payment> payments = paymentRepository.findByTraineeId(trainee.getTraineeId());

        BigDecimal totalPaidBD = payments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        double totalPaid = totalPaidBD.doubleValue();
        double totalCost = 4000.0;
        double balance = Math.max(totalCost - totalPaid, 0);

        model.addAttribute("trainee", trainee);
        model.addAttribute("payments", payments);
        model.addAttribute("totalPaid", totalPaid);
        model.addAttribute("totalCost", totalCost);
        model.addAttribute("balance", balance);
        model.addAttribute("username", username);

        return "trainee/payments";
    }

    /**
     * Process a simulated online card payment (Servicii plata)
     * URL: POST /trainee/payments/pay
     */
    @PostMapping("/payments/pay")
    public String payOnline(@RequestParam BigDecimal amount,
                            @RequestParam String cardHolder,
                            @RequestParam(defaultValue = "4242") String cardLast4,
                            Authentication authentication,
                            RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            Payment saved = saasRevenueService.processOnlineTraineePayment(
                    trainee.getTraineeId(), amount, cardHolder, cardLast4);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Online payment of " + saved.getAmount() + " RON confirmed! (" + saved.getDetails() + ")");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/trainee/payments";
    }

    /**
     * My exams & Bucharest DRPCIV Exam Sync Portal
     * URL: GET /trainee/exams
     */
    @GetMapping("/exams")
    public String exams(@RequestParam(required = false, defaultValue = "ALL") String type,
                        Authentication authentication,
                        Model model) {
        String username = authentication.getName();
        Trainee trainee = findTraineeByUsername(username);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        List<Exam> exams = examRepository.findByTraineeId(trainee.getTraineeId());
        DrpcivExamSyncService.EligibilityReport eligibility = drpcivSyncService.checkEligibility(trainee);
        List<DrpcivExamSlot> availableSlots = drpcivSyncService.getUpcomingSlots(type);

        model.addAttribute("trainee", trainee);
        model.addAttribute("exams", exams);
        model.addAttribute("eligibility", eligibility);
        model.addAttribute("availableSlots", availableSlots);
        model.addAttribute("selectedType", type);
        model.addAttribute("gatewayName", drpcivSyncService.getGatewayName());
        model.addAttribute("username", username);

        return "trainee/exams";
    }

    /**
     * Refresh Bucharest DRPCIV exam slot availability & sync statuses
     * URL: POST /trainee/exams/sync
     */
    @PostMapping("/exams/sync")
    public String syncDrpcivSlots(RedirectAttributes redirectAttributes) {
        DrpcivExamSyncService.SyncSummary summary = drpcivSyncService.syncAllWithDrpciv();
        redirectAttributes.addFlashAttribute("successMessage",
                "Synced with Bucharest DRPCIV: " + summary.getSlotsRefreshed()
                        + " official exam slots refreshed and " + summary.getExamsSynced() + " appointment(s) verified.");
        return "redirect:/trainee/exams";
    }

    /**
     * Book an official Bucharest DRPCIV Theoretical or Practical slot
     * URL: POST /trainee/exams/book/{slotId}
     */
    @PostMapping("/exams/book/{slotId}")
    public String bookDrpcivExam(@PathVariable Integer slotId,
                                 @RequestParam(defaultValue = "false") boolean demoOverride,
                                 Authentication authentication,
                                 RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            Exam booked = drpcivSyncService.bookDrpcivSlot(trainee, slotId, demoOverride);
            redirectAttributes.addFlashAttribute("successMessage",
                    "DRPCIV " + booked.getExamType() + " exam booked & synced! Confirmation Code: "
                            + booked.getDrpcivConfirmationCode() + " (" + booked.getExamCenter() + ")");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/trainee/exams";
    }

    /**
     * Cancel a scheduled DRPCIV exam appointment (releases seat back to DRPCIV pool)
     * URL: POST /trainee/exams/{examId}/cancel
     */
    @PostMapping("/exams/{examId}/cancel")
    public String cancelDrpcivExam(@PathVariable Integer examId,
                                   Authentication authentication,
                                   RedirectAttributes redirectAttributes) {
        Trainee trainee = findTraineeByUsername(authentication.getName());
        if (trainee == null) {
            return "redirect:/login";
        }

        try {
            drpcivSyncService.cancelDrpcivExam(examId, trainee.getTraineeId());
            redirectAttributes.addFlashAttribute("successMessage",
                    "DRPCIV exam appointment cancelled and seat released back to Bucharest DRPCIV.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }

        return "redirect:/trainee/exams";
    }
}
