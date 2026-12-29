package com.drivingschool;

import com.drivingschool.model.PracticeRoute;
import com.drivingschool.service.RouteGeneratorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test_routes;DB_CLOSE_DELAY=-1"
})
class RouteGeneratorTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RouteGeneratorService routeService;

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void traineeRoutePageRendersAndGeneratesBucharestRoute() throws Exception {
        mockMvc.perform(get("/trainee/routes"))
                .andExpect(status().isOk())
                .andExpect(view().name("routes/route-generator"))
                .andExpect(model().attributeExists("activeRoute", "routes", "zones"));

        mockMvc.perform(post("/trainee/routes/generate")
                        .with(csrf())
                        .param("startZone", "Piata Unirii & Alba Iulia")
                        .param("difficulty", "Exam Simulation")
                        .param("durationMinutes", "60")
                        .param("focusSkills", "Roundabouts", "Parking Maneuvers"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/trainee/routes?selectedId=*"));
    }

    @Test
    @WithMockUser(username = "popescu.marian", roles = "INSTRUCTOR")
    void instructorRoutePageRendersAndPublishesRecommendedRoute() throws Exception {
        mockMvc.perform(get("/instructor/routes"))
                .andExpect(status().isOk())
                .andExpect(view().name("routes/route-generator"));

        mockMvc.perform(post("/instructor/routes/generate")
                        .with(csrf())
                        .param("startZone", "Militari & Lujerului")
                        .param("difficulty", "Intermediate")
                        .param("durationMinutes", "90")
                        .param("recommended", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/instructor/routes?selectedId=*"));
    }

    @Test
    void generatedBucharestRoutesHaveValidGpsCoordinatesAndCheckpoints() {
        PracticeRoute route = routeService.generateAndSaveBucharestRoute(
                "Pipera (DRPCIV Exam HQ)", "Exam Simulation", 60,
                List.of("Roundabouts", "Tram & Bus Lanes"),
                "TRAINEE", 8, false);

        assertNotNull(route.getRouteId());
        assertEquals("Bucharest", route.getCity());
        assertEquals(5, route.getCheckpoints().size());
        assertTrue(route.getDistanceKm().doubleValue() > 3.0);

        // Verify all checkpoints fall inside Bucharest bounding box
        route.getCheckpoints().forEach(cp -> {
            assertTrue(cp.getLat() > 44.35 && cp.getLat() < 44.55, "Latitude should be in Bucharest: " + cp.getLat());
            assertTrue(cp.getLng() > 25.95 && cp.getLng() < 26.25, "Longitude should be in Bucharest: " + cp.getLng());
        });

        // Owner can delete their route cleanly
        routeService.deleteRoute(route.getRouteId(), 8, "TRAINEE");
        assertNull(routeService.getRouteById(route.getRouteId()));
    }
}
