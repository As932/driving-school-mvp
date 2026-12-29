package com.drivingschool.controller;

import com.drivingschool.model.*;
import com.drivingschool.repository.*;
import com.drivingschool.service.AiStudyHubService;
import com.drivingschool.service.InstructorReviewService;
import com.drivingschool.service.SaaSRevenueService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.chrono.ChronoLocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin Dashboard Controller
 * Handles admin overview dashboard
 */

@Controller
@RequestMapping("/admin")
public class AdminDashboardController {

    private final TraineeRepository traineeRepository;
    private final InstructorRepository instructorRepository;
    private final CarRepository carRepository;
    private final PaymentRepository paymentRepository;
    private final ExamRepository examRepository;
    private final SessionRepository sessionRepository;
    private final AiStudyHubService aiStudyHubService;
    private final SaaSRevenueService saasRevenueService;
    private final InstructorReviewService reviewService;

    public AdminDashboardController(TraineeRepository traineeRepository,
                                    InstructorRepository instructorRepository,
                                    CarRepository carRepository,
                                    PaymentRepository paymentRepository,
                                    ExamRepository examRepository,
                                    SessionRepository sessionRepository,
                                    AiStudyHubService aiStudyHubService,
                                    SaaSRevenueService saasRevenueService,
                                    InstructorReviewService reviewService) {
        this.traineeRepository = traineeRepository;
        this.instructorRepository = instructorRepository;
        this.carRepository = carRepository;
        this.paymentRepository = paymentRepository;
        this.examRepository = examRepository;
        this.sessionRepository = sessionRepository;
        this.aiStudyHubService = aiStudyHubService;
        this.saasRevenueService = saasRevenueService;
        this.reviewService = reviewService;
    }

    /**
     * Main admin dashboard
     * URL: GET /admin/dashboard
     */
    @GetMapping("/dashboard")
    public String dashboard(Authentication authentication, Model model) {
        String username = authentication.getName();

        // get all data
        List<Trainee> trainees = traineeRepository.findAll();
        List<Instructor> instructors = instructorRepository.findAll();
        List<Car> cars = carRepository.findAll();
        List<Payment> payments = paymentRepository.findAll();
        List<Exam> exams = examRepository.findAll();
        List<Session> sessions = sessionRepository.findAll();

        // calculate stats
        Map<String, Object> stats = new HashMap<>();

        // basic counts
        stats.put("totalTrainees", trainees.size());
        stats.put("totalInstructors", instructors.size());
        stats.put("totalCars", cars.size());
        stats.put("totalSessions", sessions.size());
        stats.put("totalExams", exams.size());

        // active counts
        long activeTrainees = trainees.stream()
                .filter(t -> "Active".equals(t.getStatus()))
                .count();
        stats.put("activeTrainees", (int) activeTrainees);

        // session statistics
        long completedSessions = sessions.stream()
                .filter(s -> s.isCompleted())
                .count();
        stats.put("completedSessions", (int) completedSessions);

        long upcomingSessions = sessions.stream()
                .filter(s -> s.isScheduled())
                .filter(s -> s.isUpcoming())
                .count();
        stats.put("upcomingSessions", (int) upcomingSessions);

        // exam stats
        long passedExams = exams.stream()
                .filter(e -> "Passed".equals(e.getStatus()))
                .count();
        stats.put("passedExams", (int) passedExams);

        long upcomingExams = exams.stream()
                .filter(e -> e.isUpcoming())
                .count();
        stats.put("upcomingExams", (int) upcomingExams);

        // revenue stats
        BigDecimal totalRevenue = payments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        stats.put("totalRevenue", totalRevenue.doubleValue());

        // this month's revenue
        LocalDate startOfMonth = LocalDate.now().withDayOfMonth(1);
        BigDecimal monthlyRevenue = payments.stream()
                .filter(p -> !p.getPaymentDate().isBefore(ChronoLocalDate.from(startOfMonth.atStartOfDay())))
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        stats.put("monthlyRevenue", monthlyRevenue.doubleValue());

        // AI Pro subscription metrics (Taxa servicii AI pentru elevi)
        stats.put("aiProSubscribers", aiStudyHubService.getActiveProSubscribersCount());
        stats.put("aiMonthlyRevenue", aiStudyHubService.getMonthlyAiRevenue().doubleValue());

        // Full 3-stream SaaS platform revenue summary
        SaaSRevenueService.PlatformRevenueSummary revenueSummary = saasRevenueService.getPlatformRevenueSummary();

        // recent enrollments
        List<Trainee> recentTrainees = trainees.stream()
                .sorted((t1, t2) -> t2.getEnrollmentDate().compareTo(t1.getEnrollmentDate()))
                .limit(5)
                .toList();

        // recent payments
        List<Payment> recentPayments = payments.stream()
                .sorted((p1, p2) -> p2.getPaymentDate().compareTo(p1.getPaymentDate()))
                .limit(5)
                .toList();

        // upcoming sessions
        List<Session> upcomingSessionsList = sessions.stream()
                .filter(s -> s.isScheduled())
                .filter(s -> s.isUpcoming())
                .sorted((s1, s2) -> s1.getStartDateTime().compareTo(s2.getStartDateTime()))
                .limit(5)
                .toList();

        // add to model
        model.addAttribute("stats", stats);
        model.addAttribute("revenueSummary", revenueSummary);
        model.addAttribute("pendingChangeRequestsCount", reviewService.countPendingChangeRequests());
        model.addAttribute("recentTrainees", recentTrainees);
        model.addAttribute("recentPayments", recentPayments);
        model.addAttribute("upcomingSessions", upcomingSessionsList);
        model.addAttribute("username", username);

        return "admin/dashboard";
    }

    /**
     * Switch the driving school's SaaS subscription tier (Abonament SaaS)
     * URL: POST /admin/saas/plan
     */
    @PostMapping("/saas/plan")
    public String updateSaasPlan(@RequestParam String planTier, RedirectAttributes redirectAttributes) {
        SchoolSubscription updated = saasRevenueService.updateSchoolPlan(planTier);
        redirectAttributes.addFlashAttribute("successMessage",
                "School SaaS Plan updated to " + updated.getPlanTier()
                        + " (" + updated.getMonthlyFee() + " RON/mo • " + updated.getCommissionRatePct() + "% enrollment commission).");
        return "redirect:/admin/dashboard";
    }
}
