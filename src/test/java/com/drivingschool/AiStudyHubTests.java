package com.drivingschool;

import com.drivingschool.model.AiChatMessage;
import com.drivingschool.model.AiSubscription;
import com.drivingschool.model.TheoryQuestion;
import com.drivingschool.service.AiStudyHubService;
import com.drivingschool.service.AiTutorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.logout;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test_ai_hub;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key="
})
class AiStudyHubTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AiStudyHubService studyHubService;

    @Autowired
    private AiTutorService tutorService;

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void aiHubAndQuizPagesRenderCleanly() throws Exception {
        mockMvc.perform(get("/trainee/ai-hub")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/ai-hub/quiz?mode=STANDARD")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/ai-hub/quiz?mode=TOPIC&topic=Priority")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminDashboardRendersAiRevenueMetrics() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("stats"));
        assertTrue(studyHubService.getActiveProSubscribersCount() >= 2);
        assertTrue(studyHubService.getMonthlyAiRevenue().doubleValue() >= 98.0);
    }

    @Test
    void freePlanQuotaAndProToggleWorkEndToEnd() {
        // Trainee 3 starts without an AI Pro subscription (FREE)
        AiSubscription initial = studyHubService.getSubscription(3);
        assertFalse(initial.isProActive());

        // Personalized quiz is gated behind AI Pro
        assertThrows(IllegalStateException.class, () ->
                studyHubService.generateQuiz(3, "PERSONALIZED", null));

        // 3 free AI Q&A questions succeed (English & Romanian)
        AiChatMessage m1 = tutorService.askQuestion(3, "Who has priority inside a roundabout?");
        assertEquals("Priority", m1.getMatchedTopic());
        assertTrue(m1.getAiAnswer().toLowerCase().contains("roundabout"));

        AiChatMessage m2 = tutorService.askQuestion(3, "Care sunt limitele de viteza pentru incepatori?");
        assertEquals("Speed Limits", m2.getMatchedTopic());
        assertTrue(m2.getAiAnswer().contains("20 km/h"));

        AiChatMessage m3 = tutorService.askQuestion(3, "How many correct answers to pass DRPCIV?");
        assertTrue(m3.getAiAnswer().contains("22"));

        // 4th question on FREE plan is blocked
        assertThrows(IllegalStateException.class, () ->
                tutorService.askQuestion(3, "When can I park on the sidewalk?"));

        // Activate AI Pro -> unlocks unlimited Q&A + Personalized Quiz
        AiSubscription pro = studyHubService.toggleProSubscription(3);
        assertTrue(pro.isProActive());

        AiChatMessage m4 = tutorService.askQuestion(3, "When can I park on the sidewalk?");
        assertEquals("Parking & Stopping", m4.getMatchedTopic());
        assertTrue(m4.getAiAnswer().contains("1 meter"));

        List<TheoryQuestion> personalized = studyHubService.generateQuiz(3, "PERSONALIZED", null);
        assertEquals(8, personalized.size());
    }

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void personalizedQuizPrioritizesMissedQuestionsAndSubmitRendersResult() throws Exception {
        // Activate AI Pro for Trainee 1 (stanciu.andreea) who has seeded missed questions #2 & #6
        AiSubscription sub = studyHubService.getSubscription(1);
        if (!sub.isProActive()) {
            studyHubService.toggleProSubscription(1);
        }

        List<TheoryQuestion> adaptive = studyHubService.generateQuiz(1, "PERSONALIZED", null);
        assertEquals(8, adaptive.size());
        assertTrue(adaptive.stream().anyMatch(q -> "Previously Missed".equals(q.getAdaptiveReason())));

        // Grade via controller POST and verify result page renders cleanly
        var req = post("/trainee/ai-hub/quiz/submit")
                .with(csrf())
                .param("quizMode", "PERSONALIZED")
                .param("topicFocus", "Adaptive AI Focus");

        for (TheoryQuestion q : adaptive) {
            req.param("questionIds", String.valueOf(q.getQuestionId()));
            req.param("answer_" + q.getQuestionId(), q.getCorrectOption());
        }

        mockMvc.perform(req)
                .andExpect(status().isOk())
                .andExpect(view().name("trainee/ai-quiz-result"))
                .andExpect(model().attributeExists("result"));
    }
}
