package com.drivingschool.service;

import com.drivingschool.model.AiChatMessage;
import com.drivingschool.model.AiSubscription;
import com.drivingschool.model.TheoryQuestion;
import com.drivingschool.model.TopicMastery;
import com.drivingschool.repository.AiHubRepository;
import com.drivingschool.repository.TheoryQuizRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * Dual-mode AI Traffic-Law Q&A Assistant:
 * 1. If a Gemini API key is configured (GEMINI_API_KEY), calls Gemini for live answers.
 * 2. Otherwise (or on network fallback), uses an intelligent built-in Romanian DRPCIV / OUG 195/2002
 *    knowledge engine + TheoryQuestion retrieval so the MVP works reliably with zero billing.
 */
@Service
public class AiTutorService {

    private final AiHubRepository aiHubRepository;
    private final TheoryQuizRepository quizRepository;
    private final AiStudyHubService studyHubService;
    private final ObjectMapper objectMapper;
    private final String geminiApiKey;
    private final String geminiModel;

    private static final List<KnowledgeRule> KNOWLEDGE_BASE = List.of(
            new KnowledgeRule("Priority",
                    List.of("roundabout", "giratoriu", "sens giratoriu", "cerc"),
                    "Roundabout (Sens Giratoriu) Rules: Vehicles already circulating inside the roundabout have right-of-way over vehicles entering it. Signal right when exiting, and stay in the right lane if taking the first exit. Always yield before crossing the dashed yield line."),
            new KnowledgeRule("Priority",
                    List.of("priority", "prioritate", "intersection", "intersectie", "dreapta", "tram", "tramvai", "police", "politist", "agent"),
                    "Intersection Priority Hierarchy (OUG 195/2002): 1) Police officer signals (highest), 2) Emergency vehicles with lights + siren, 3) Traffic lights, 4) Road signs (STOP / Yield / Priority Road), 5) Road markings, 6) General rules — in unmarked equal intersections, right-hand priority (prioritate de dreapta) applies, and trams moving straight have priority over cars."),
            new KnowledgeRule("Speed Limits",
                    List.of("speed", "viteza", "km/h", "beginner", "incepator", "lamaie", "autostrada", "motorway", "localitate", "limit"),
                    "Category B Speed Limits in Romania: 50 km/h in localities, 90 km/h on national/county roads outside cities, 100 km/h on European express roads (E), 120 km/h on expressways (drum expres), and 130 km/h on motorways (autostrada). Beginner drivers (<1 year experience) must drive 20 km/h below the limit outside localities and display the yellow beginner sign ('lamaia')."),
            new KnowledgeRule("Parking & Stopping",
                    List.of("park", "parcare", "stop", "oprire", "stationare", "trotuar", "sidewalk", "25m", "25 m", "crosswalk", "pietoni"),
                    "Stopping vs. Parking (Oprire vs. Stationare): Immobilizing a vehicle for up to 5 minutes is 'oprire'; over 5 minutes is 'stationare'. Both are strictly forbidden within 25 meters before and after intersections and pedestrian crossings, on bridges, tunnels, or curves with poor visibility. Sidewalk parking is only legal where signed AND at least 1 meter remains for pedestrians."),
            new KnowledgeRule("Sanctions & Points",
                    List.of("alcohol", "alcool", "alcoolemie", "bautura", "drink", "drunk", "bac"),
                    "Alcohol Rules in Romania: Strict 0.00 zero-tolerance policy. Up to 0.40 mg/l pure alcohol in breath (0.80 g/l blood) is a contravention leading to a heavy fine and 90-day license suspension. Above 0.40 mg/l breath (0.80 g/l blood) is a criminal offense (infractiune) resulting in license cancellation."),
            new KnowledgeRule("Sanctions & Points",
                    List.of("points", "puncte", "suspend", "suspendare", "permis", "fine", "amenda", "sanction", "sanctiuni"),
                    "Penalty Points & Suspension: Accumulating 15 penalty points within 6 months leads to a 30-day license suspension. Serious offenses like running a red light, failing to yield to pedestrians, or exceeding speed by >50 km/h trigger immediate suspension (30, 60, 90, or 120 days)."),
            new KnowledgeRule("Sanctions & Points",
                    List.of("drpciv", "exam", "examen", "chestionar", "sala", "pass", "promovare", "26", "22", "intrebari"),
                    "DRPCIV Theoretical Exam (Category B): You receive 26 questions to solve in 30 minutes. You need at least 22 correct answers to pass (maximum 4 mistakes allowed). Once you get 5 wrong answers, the exam stops automatically. Practical exam requires completing 30 mandatory driving hours."),
            new KnowledgeRule("Traffic Signs",
                    List.of("sign", "indicator", "stop", "yield", "cedeaza", "line", "linie", "continua", "semafor", "light", "flashing", "intermitent"),
                    "Key Traffic Signs & Markings: STOP (red octagon) requires a complete wheel stop at the line; Yield/Cedeaza (inverted triangle) requires slowing and giving way. A flashing yellow light means proceed cautiously according to signs/right-hand rule. Crossing a solid continuous white longitudinal line is strictly forbidden."),
            new KnowledgeRule("Safety & First Aid",
                    List.of("overtake", "depasire", "aquaplaning", "acvaplanare", "first aid", "prim ajutor", "trusa", "kit", "triangle", "triunghi", "extinguisher", "stingator"),
                    "Safety & Mandatory Car Kit: Every car in Romania must carry a valid first-aid kit, 2 reflective warning triangles (placed >=30m behind the car outside cities), and a valid fire extinguisher. If aquaplaning occurs, ease off the gas and keep the steering wheel straight without braking hard. Overtaking is prohibited on crosswalks, rail crossings, intersections without priority, and within 50m of them.")
    );

    public AiTutorService(AiHubRepository aiHubRepository,
                          TheoryQuizRepository quizRepository,
                          AiStudyHubService studyHubService,
                          ObjectMapper objectMapper,
                          @Value("${ai.gemini.api-key:}") String geminiApiKey,
                          @Value("${ai.gemini.model:gemini-2.0-flash}") String geminiModel) {
        this.aiHubRepository = aiHubRepository;
        this.quizRepository = quizRepository;
        this.studyHubService = studyHubService;
        this.objectMapper = objectMapper;
        this.geminiApiKey = geminiApiKey != null ? geminiApiKey.trim() : "";
        this.geminiModel = geminiModel;
    }

    public boolean isLiveGeminiConfigured() {
        return !geminiApiKey.isEmpty();
    }

    public List<AiChatMessage> getRecentHistory(Integer traineeId) {
        return aiHubRepository.findRecentChatMessages(traineeId, 10);
    }

    @Transactional
    public AiChatMessage askQuestion(Integer traineeId, String rawQuestion) {
        if (rawQuestion == null || rawQuestion.isBlank()) {
            throw new IllegalArgumentException("Please enter a traffic law or driving exam question.");
        }
        String question = rawQuestion.trim();
        if (question.length() > 600) {
            throw new IllegalArgumentException("Question must be 600 characters or fewer.");
        }

        AiSubscription sub = aiHubRepository.findOrCreateSubscription(traineeId);
        if (!sub.isProActive()) {
            int remaining = studyHubService.getRemainingFreeQuestions(sub);
            if (remaining <= 0) {
                throw new IllegalStateException("You have used all " + studyHubService.getFreeQaLimit()
                        + " free AI Q&A questions. Activate AI Pro (49 RON/month) for unlimited traffic-law tutoring!");
            }
            aiHubRepository.incrementFreeQuestionsUsed(traineeId);
        }

        TopicMastery weakest = studyHubService.getWeakestTopic(traineeId);
        AnswerPayload payload = null;

        if (isLiveGeminiConfigured()) {
            payload = tryCallGemini(question, weakest);
        }
        if (payload == null) {
            payload = answerWithBuiltInEngine(question, weakest);
        }

        aiHubRepository.saveChatMessage(traineeId, question, payload.answer, payload.topic, payload.poweredBy);

        List<AiChatMessage> latest = aiHubRepository.findRecentChatMessages(traineeId, 1);
        return latest.isEmpty()
                ? new AiChatMessage(null, traineeId, question, payload.answer, payload.topic, payload.poweredBy, null)
                : latest.getFirst();
    }

    private AnswerPayload tryCallGemini(String question, TopicMastery weakest) {
        try {
            String prompt = "You are a concise, helpful Romanian Driving School (DRPCIV / OUG 195/2002) AI tutor. "
                    + "Answer the trainee's question clearly in 3-5 sentences, replying in the same language as the question (Romanian or English). "
                    + (weakest != null ? "Note: the trainee's current weakest quiz topic is " + weakest.getTopic() + ". " : "")
                    + "Question: " + question;

            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt))))
            );

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(8))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + geminiModel + ":generateContent?key=" + geminiApiKey))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
                if (!textNode.isMissingNode() && !textNode.asText().isBlank()) {
                    String text = textNode.asText().trim();
                    if (text.length() > 1950) {
                        text = text.substring(0, 1950) + "...";
                    }
                    return new AnswerPayload(text, "AI Tutor", "Gemini AI");
                }
            }
        } catch (Exception ignored) {
            // Gracefully fall back to built-in driving knowledge engine
        }
        return null;
    }

    private AnswerPayload answerWithBuiltInEngine(String question, TopicMastery weakest) {
        String lower = normalizeForMatching(question);
        KnowledgeRule bestRule = null;
        int bestScore = 0;

        for (KnowledgeRule rule : KNOWLEDGE_BASE) {
            int score = 0;
            for (String kw : rule.keywords) {
                if (lower.contains(kw)) {
                    score += kw.length() >= 6 ? 3 : 2;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestRule = rule;
            }
        }

        // Also check the TheoryQuestion bank for closely related official explanations
        TheoryQuestion relatedQ = findBestMatchingQuestion(lower);

        StringBuilder answer = new StringBuilder();
        String matchedTopic = "General DRPCIV";

        if (bestRule != null && bestScore > 0) {
            matchedTopic = bestRule.topic;
            answer.append(bestRule.response);
            if (relatedQ != null && relatedQ.getTopic().equals(bestRule.topic)) {
                answer.append("\n\nRelated DRPCIV rule: ").append(relatedQ.getExplanation());
            }
        } else if (relatedQ != null) {
            matchedTopic = relatedQ.getTopic();
            answer.append("Based on Romanian DRPCIV rules (").append(relatedQ.getTopic()).append("): ")
                    .append(relatedQ.getExplanation());
        } else {
            answer.append("Here is a quick DRPCIV study guide for your question: always follow the traffic hierarchy ")
                    .append("(police officer > emergency vehicles > traffic lights > road signs > right-hand priority), ")
                    .append("respect speed limits (50 km/h city / 90 km/h national / 130 km/h motorway, -20 km/h outside cities for beginners), ")
                    .append("and avoid stopping within 25m of intersections or crosswalks. ")
                    .append("Try asking specifically about roundabouts, speed limits, parking rules, alcohol limits, or DRPCIV exam scoring!");
        }

        if (weakest != null) {
            answer.append("\n\nPersonalized Study Tip: Your current focus area is ")
                    .append(weakest.getTopic())
                    .append(" (").append(weakest.getAccuracyPercentage()).append("% accuracy). ")
                    .append("Try a quick drill on this topic before your next lesson!");
        }

        return new AnswerPayload(answer.toString(), matchedTopic, "Built-in Driving AI");
    }

    private TheoryQuestion findBestMatchingQuestion(String normalizedQuery) {
        Set<String> tokens = new HashSet<>();
        for (String w : normalizedQuery.split("[^a-z0-9]+")) {
            if (w.length() >= 4) {
                tokens.add(w);
            }
        }
        if (tokens.isEmpty()) return null;

        TheoryQuestion best = null;
        int bestHits = 0;
        for (TheoryQuestion q : quizRepository.findAllQuestions()) {
            String hay = normalizeForMatching(q.getQuestionText() + " " + q.getExplanation() + " " + q.getTopic());
            int hits = 0;
            for (String token : tokens) {
                if (hay.contains(token)) hits++;
            }
            if (hits > bestHits) {
                bestHits = hits;
                best = q;
            }
        }
        return bestHits >= 2 ? best : null;
    }

    private String normalizeForMatching(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT)
                .replace('ă', 'a').replace('â', 'a').replace('î', 'i')
                .replace('ș', 's').replace('ş', 's').replace('ț', 't').replace('ţ', 't');
    }

    private record KnowledgeRule(String topic, List<String> keywords, String response) {}
    private record AnswerPayload(String answer, String topic, String poweredBy) {}
}
