package com.drivingschool.controller;

import com.drivingschool.model.*;
import com.drivingschool.repository.AppUserRepository;
import com.drivingschool.repository.TraineeRepository;
import com.drivingschool.service.AiStudyHubService;
import com.drivingschool.service.AiTutorService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

/**
 * Controller for the Trainee AI Study Hub:
 * - Adaptive DRPCIV personalized quizzes
 * - AI Traffic-Law Q&A Tutor
 * - Optional AI Pro subscription plan toggle (Taxa servicii AI pentru elevi)
 */
@Controller
@RequestMapping("/trainee/ai-hub")
public class AiStudyHubController {

    private final TraineeRepository traineeRepository;
    private final AppUserRepository appUserRepository;
    private final AiStudyHubService studyHubService;
    private final AiTutorService tutorService;

    public AiStudyHubController(TraineeRepository traineeRepository,
                                AppUserRepository appUserRepository,
                                AiStudyHubService studyHubService,
                                AiTutorService tutorService) {
        this.traineeRepository = traineeRepository;
        this.appUserRepository = appUserRepository;
        this.studyHubService = studyHubService;
        this.tutorService = tutorService;
    }

    private Trainee findTrainee(Authentication authentication) {
        AppUser appUser = appUserRepository.findByUsername(authentication.getName());
        if (appUser == null) return null;
        return traineeRepository.findAll().stream()
                .filter(t -> t.getUserId() != null && t.getUserId().equals(appUser.getUserId()))
                .findFirst()
                .orElse(null);
    }

    @GetMapping
    public String showHub(Authentication authentication, Model model) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        AiSubscription subscription = studyHubService.getSubscription(trainee.getTraineeId());
        List<TopicMastery> topicMastery = studyHubService.getTopicMastery(trainee.getTraineeId());
        TopicMastery weakestTopic = studyHubService.getWeakestTopic(trainee.getTraineeId());
        List<QuizAttempt> attempts = studyHubService.getRecentAttempts(trainee.getTraineeId());
        List<AiChatMessage> chatHistory = tutorService.getRecentHistory(trainee.getTraineeId());

        int totalAnswered = topicMastery.stream().mapToInt(TopicMastery::getTotalAnswered).sum();
        int totalWrong = topicMastery.stream().mapToInt(TopicMastery::getTotalWrong).sum();
        int overallAccuracy = totalAnswered > 0 ? (int) Math.round(((totalAnswered - totalWrong) * 100.0) / totalAnswered) : 0;
        long passedQuizzes = attempts.stream().filter(QuizAttempt::isPassed).count();

        model.addAttribute("trainee", trainee);
        model.addAttribute("subscription", subscription);
        model.addAttribute("proMonthlyFee", studyHubService.getProMonthlyFee());
        model.addAttribute("freeQaLimit", studyHubService.getFreeQaLimit());
        model.addAttribute("remainingFreeQa", studyHubService.getRemainingFreeQuestions(subscription));
        model.addAttribute("topicMastery", topicMastery);
        model.addAttribute("weakestTopic", weakestTopic);
        model.addAttribute("topics", studyHubService.getAllTopics());
        model.addAttribute("attempts", attempts.stream().limit(8).toList());
        model.addAttribute("chatHistory", chatHistory);
        model.addAttribute("overallAccuracy", overallAccuracy);
        model.addAttribute("totalAttempts", attempts.size());
        model.addAttribute("passedQuizzes", passedQuizzes);
        model.addAttribute("liveGemini", tutorService.isLiveGeminiConfigured());

        return "trainee/ai-hub";
    }

    @PostMapping("/plan/toggle")
    public String togglePlan(Authentication authentication, RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        AiSubscription updated = studyHubService.toggleProSubscription(trainee.getTraineeId());
        if (updated.isProActive()) {
            redirectAttributes.addFlashAttribute("successMessage",
                    "AI Pro Plan activated (" + studyHubService.getProMonthlyFee() + " RON/month)! Personalized Adaptive Quizzes and unlimited AI Q&A are now unlocked.");
        } else {
            redirectAttributes.addFlashAttribute("successMessage",
                    "Switched back to the Free Plan. Standard DRPCIV practice quizzes remain available anytime.");
        }
        return "redirect:/trainee/ai-hub";
    }

    @PostMapping("/ask")
    public String askAiTutor(@RequestParam String question,
                             Authentication authentication,
                             RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        try {
            tutorService.askQuestion(trainee.getTraineeId(), question);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trainee/ai-hub#ai-chat";
    }

    @GetMapping("/quiz")
    public String startQuiz(@RequestParam(defaultValue = "STANDARD") String mode,
                            @RequestParam(required = false) String topic,
                            Authentication authentication,
                            Model model,
                            RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        try {
            List<TheoryQuestion> questions = studyHubService.generateQuiz(trainee.getTraineeId(), mode, topic);
            if (questions.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "No questions found for this selection.");
                return "redirect:/trainee/ai-hub";
            }

            String quizTitle = switch (mode.toUpperCase(Locale.ROOT)) {
                case "PERSONALIZED" -> "🧠 Personalized AI Adaptive Quiz";
                case "TOPIC" -> "🎯 Topic Drill: " + (topic != null ? topic : "Selected Topic");
                default -> "📝 Standard DRPCIV Practice Test";
            };

            model.addAttribute("trainee", trainee);
            model.addAttribute("questions", questions);
            model.addAttribute("quizMode", mode.toUpperCase(Locale.ROOT));
            model.addAttribute("topicFocus", topic != null ? topic : "");
            model.addAttribute("quizTitle", quizTitle);

            return "trainee/ai-quiz";
        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/trainee/ai-hub";
        }
    }

    @PostMapping("/quiz/submit")
    public String submitQuiz(@RequestParam String quizMode,
                             @RequestParam(required = false) String topicFocus,
                             @RequestParam List<Integer> questionIds,
                             @RequestParam Map<String, String> allParams,
                             Authentication authentication,
                             Model model,
                             RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        try {
            Map<Integer, String> submittedAnswers = new HashMap<>();
            for (Integer qId : questionIds) {
                String ans = allParams.get("answer_" + qId);
                if (ans != null && !ans.isBlank()) {
                    submittedAnswers.put(qId, ans);
                }
            }

            AiStudyHubService.QuizResult result = studyHubService.gradeQuiz(
                    trainee.getTraineeId(), quizMode, topicFocus, questionIds, submittedAnswers);

            AiSubscription sub = studyHubService.getSubscription(trainee.getTraineeId());

            model.addAttribute("trainee", trainee);
            model.addAttribute("result", result);
            model.addAttribute("subscription", sub);

            return "trainee/ai-quiz-result";
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", "Could not grade quiz: " + e.getMessage());
            return "redirect:/trainee/ai-hub";
        }
    }
}
