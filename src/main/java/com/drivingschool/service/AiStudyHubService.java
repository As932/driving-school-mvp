package com.drivingschool.service;

import com.drivingschool.model.AiSubscription;
import com.drivingschool.model.QuizAttempt;
import com.drivingschool.model.TheoryQuestion;
import com.drivingschool.model.TopicMastery;
import com.drivingschool.repository.AiHubRepository;
import com.drivingschool.repository.TheoryQuizRepository;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Core business logic for the AI Study Hub:
 * - Optional AI Pro subscription management (Taxa servicii AI pentru elevi)
 * - Adaptive DRPCIV quiz generation targeting past mistakes & weak topics
 * - Quiz grading, mastery tracking, and personalized study recommendations
 */
@Service
public class AiStudyHubService {

    private final TheoryQuizRepository quizRepository;
    private final AiHubRepository aiHubRepository;
    private final BigDecimal proMonthlyFee;
    private final int freeQaLimit;

    public AiStudyHubService(TheoryQuizRepository quizRepository,
                             AiHubRepository aiHubRepository,
                             @Value("${ai.plan.monthly-fee:49.00}") BigDecimal proMonthlyFee,
                             @Value("${ai.plan.free-qa-limit:3}") int freeQaLimit) {
        this.quizRepository = quizRepository;
        this.aiHubRepository = aiHubRepository;
        this.proMonthlyFee = proMonthlyFee;
        this.freeQaLimit = freeQaLimit;
    }

    public BigDecimal getProMonthlyFee() {
        return proMonthlyFee;
    }

    public int getFreeQaLimit() {
        return freeQaLimit;
    }

    public AiSubscription getSubscription(Integer traineeId) {
        return aiHubRepository.findOrCreateSubscription(traineeId);
    }

    public int getRemainingFreeQuestions(AiSubscription subscription) {
        if (subscription.isProActive()) {
            return Integer.MAX_VALUE;
        }
        int used = subscription.getFreeQuestionsUsed() != null ? subscription.getFreeQuestionsUsed() : 0;
        return Math.max(0, freeQaLimit - used);
    }

    @Transactional
    public AiSubscription toggleProSubscription(Integer traineeId) {
        AiSubscription current = aiHubRepository.findOrCreateSubscription(traineeId);
        if (current.isProActive()) {
            aiHubRepository.downgradeToFreePlan(traineeId);
        } else {
            aiHubRepository.activateProPlan(traineeId, proMonthlyFee);
        }
        return aiHubRepository.findOrCreateSubscription(traineeId);
    }

    public List<String> getAllTopics() {
        return quizRepository.findAllTopics();
    }

    public List<TopicMastery> getTopicMastery(Integer traineeId) {
        return quizRepository.getTopicMasteryForTrainee(traineeId);
    }

    public TopicMastery getWeakestTopic(Integer traineeId) {
        List<TopicMastery> masteries = quizRepository.getTopicMasteryForTrainee(traineeId);
        return masteries.stream()
                .filter(m -> m.getTotalAnswered() > 0 && m.getAccuracyPercentage() < 85)
                .min(Comparator.comparingInt(TopicMastery::getAccuracyPercentage)
                        .thenComparing(Comparator.comparingInt(TopicMastery::getTotalWrong).reversed()))
                .orElse(null);
    }

    public List<QuizAttempt> getRecentAttempts(Integer traineeId) {
        return quizRepository.findAttemptsByTraineeId(traineeId);
    }

    public int getActiveProSubscribersCount() {
        return aiHubRepository.countActiveProSubscribers();
    }

    public BigDecimal getMonthlyAiRevenue() {
        return aiHubRepository.getMonthlyAiRecurringRevenue();
    }

    /**
     * Generates a quiz in STANDARD, PERSONALIZED (adaptive AI), or TOPIC mode.
     */
    public List<TheoryQuestion> generateQuiz(Integer traineeId, String mode, String topic) {
        String normalizedMode = mode != null ? mode.toUpperCase(Locale.ROOT) : "STANDARD";

        if ("PERSONALIZED".equals(normalizedMode)) {
            AiSubscription sub = aiHubRepository.findOrCreateSubscription(traineeId);
            if (!sub.isProActive()) {
                throw new IllegalStateException("Personalized Adaptive AI Quizzes require the AI Pro plan. Activate AI Pro above to unlock!");
            }
            return generatePersonalizedQuiz(traineeId, 8);
        }

        if ("TOPIC".equals(normalizedMode) && topic != null && !topic.isBlank()) {
            List<TheoryQuestion> topicQuestions = new ArrayList<>(quizRepository.findByTopic(topic));
            Collections.shuffle(topicQuestions);
            topicQuestions.forEach(q -> q.setAdaptiveReason("Topic Drill: " + topic));
            return topicQuestions;
        }

        // STANDARD mixed DRPCIV practice test (10 balanced questions across all topics)
        List<TheoryQuestion> all = new ArrayList<>(quizRepository.findAllQuestions());
        Collections.shuffle(all);
        List<TheoryQuestion> selected = all.stream().limit(10).toList();
        selected.forEach(q -> q.setAdaptiveReason("DRPCIV Exam Simulation"));
        return selected;
    }

    private List<TheoryQuestion> generatePersonalizedQuiz(Integer traineeId, int targetSize) {
        LinkedHashMap<Integer, TheoryQuestion> selected = new LinkedHashMap<>();

        // 1. Prioritize previously missed questions (spaced repetition of mistakes)
        List<TheoryQuestion> missed = quizRepository.findPreviouslyWrongQuestions(traineeId);
        for (TheoryQuestion q : missed) {
            if (selected.size() >= Math.min(4, targetSize)) break;
            q.setAdaptiveReason("Previously Missed");
            selected.put(q.getQuestionId(), q);
        }

        // 2. Prioritize questions from weakest topics (lowest accuracy first)
        List<TopicMastery> masteries = quizRepository.getTopicMasteryForTrainee(traineeId);
        List<String> priorityTopics = masteries.stream()
                .sorted(Comparator.comparingInt((TopicMastery m) -> m.getTotalAnswered() > 0 ? m.getAccuracyPercentage() : 70)
                        .thenComparing(Comparator.comparingInt(TopicMastery::getTotalWrong).reversed()))
                .map(TopicMastery::getTopic)
                .toList();

        for (String weakTopic : priorityTopics) {
            if (selected.size() >= targetSize) break;
            List<TheoryQuestion> topicQs = new ArrayList<>(quizRepository.findByTopic(weakTopic));
            Collections.shuffle(topicQs);
            int addedFromTopic = 0;
            for (TheoryQuestion q : topicQs) {
                if (selected.size() >= targetSize || addedFromTopic >= 2) break;
                if (!selected.containsKey(q.getQuestionId())) {
                    q.setAdaptiveReason("Weak Topic Focus: " + weakTopic);
                    selected.put(q.getQuestionId(), q);
                    addedFromTopic++;
                }
            }
        }

        // 3. Fill any remaining slots with unseen or remaining questions
        if (selected.size() < targetSize) {
            List<TheoryQuestion> unseen = new ArrayList<>(quizRepository.findUnseenQuestions(traineeId));
            Collections.shuffle(unseen);
            for (TheoryQuestion q : unseen) {
                if (selected.size() >= targetSize) break;
                if (!selected.containsKey(q.getQuestionId())) {
                    q.setAdaptiveReason("New Challenge");
                    selected.put(q.getQuestionId(), q);
                }
            }
        }

        return new ArrayList<>(selected.values());
    }

    @Transactional
    public QuizResult gradeQuiz(Integer traineeId,
                                String quizMode,
                                String topicFocus,
                                List<Integer> questionIds,
                                Map<Integer, String> submittedAnswers) {
        if (questionIds == null || questionIds.isEmpty()) {
            throw new IllegalArgumentException("No quiz questions were submitted.");
        }

        List<QuestionReview> reviews = new ArrayList<>();
        int correctCount = 0;
        Map<String, Integer> missedTopics = new LinkedHashMap<>();

        for (Integer qId : questionIds) {
            TheoryQuestion question = quizRepository.findQuestionById(qId);
            if (question == null) continue;

            String chosen = submittedAnswers.get(qId);
            boolean isCorrect = chosen != null && chosen.equalsIgnoreCase(question.getCorrectOption());

            if (isCorrect) {
                correctCount++;
            } else {
                missedTopics.merge(question.getTopic(), 1, Integer::sum);
            }

            quizRepository.recordQuestionResult(traineeId, qId, isCorrect);
            reviews.add(new QuestionReview(question, chosen, isCorrect));
        }

        int total = reviews.size();
        String focusLabel = (topicFocus != null && !topicFocus.isBlank())
                ? topicFocus
                : ("PERSONALIZED".equalsIgnoreCase(quizMode) ? "Adaptive AI Focus" : "Mixed DRPCIV");

        quizRepository.saveQuizAttempt(traineeId, quizMode, focusLabel, total, correctCount);

        int percentage = total > 0 ? (int) Math.round((correctCount * 100.0) / total) : 0;
        boolean passed = percentage >= 80;

        String recommendation = buildStudyRecommendation(passed, missedTopics, percentage);
        return new QuizResult(quizMode, focusLabel, total, correctCount, percentage, passed, recommendation, reviews, missedTopics);
    }

    private String buildStudyRecommendation(boolean passed, Map<String, Integer> missedTopics, int percentage) {
        if (missedTopics.isEmpty()) {
            return "Perfect score! You are showing strong DRPCIV exam readiness. Keep practicing full simulations to stay sharp.";
        }
        String topMissed = missedTopics.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .limit(2)
                .collect(Collectors.joining(" and "));

        if (passed) {
            return "Great job passing with " + percentage + "%! To lock in a 100% DRPCIV score, review your mistakes in "
                    + topMissed + " — your next Personalized AI Quiz will automatically re-test them.";
        }
        return "You scored " + percentage + "% (DRPCIV requires ~85%). Focus next on "
                + topMissed + ". Ask the AI Tutor below about any rule that felt unclear, then run a Personalized AI Quiz to master those questions.";
    }

    @Getter
    @AllArgsConstructor
    public static class QuestionReview {
        private final TheoryQuestion question;
        private final String selectedOption;
        private final boolean correct;
    }

    @Getter
    @AllArgsConstructor
    public static class QuizResult {
        private final String quizMode;
        private final String topicFocus;
        private final int totalQuestions;
        private final int correctCount;
        private final int percentage;
        private final boolean passed;
        private final String aiRecommendation;
        private final List<QuestionReview> reviews;
        private final Map<String, Integer> missedTopics;
    }
}
