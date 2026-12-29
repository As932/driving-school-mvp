package com.drivingschool;

import com.drivingschool.config.DatabaseInitializer;
import com.drivingschool.model.DrpcivExamSlot;
import com.drivingschool.model.Exam;
import com.drivingschool.model.Trainee;
import com.drivingschool.repository.DrpcivSlotRepository;
import com.drivingschool.repository.ExamRepository;
import com.drivingschool.repository.TraineeRepository;
import com.drivingschool.service.DrpcivExamSyncService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
        "spring.datasource.url=jdbc:h2:mem:test_drpciv_sync;DB_CLOSE_DELAY=-1"
})
class DrpcivExamSyncTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DrpcivExamSyncService drpcivSyncService;

    @Autowired
    private DrpcivSlotRepository slotRepository;

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private TraineeRepository traineeRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseInitializer databaseInitializer;

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void traineeDrpcivExamPageAndSyncRenderCleanly() throws Exception {
        mockMvc.perform(get("/trainee/exams"))
                .andExpect(status().isOk())
                .andExpect(view().name("trainee/exams"))
                .andExpect(model().attributeExists("eligibility", "availableSlots", "exams", "gatewayName"));

        mockMvc.perform(get("/trainee/exams?type=Theoretical")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/exams?type=Practical")).andExpect(status().isOk());

        mockMvc.perform(post("/trainee/exams/sync").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trainee/exams"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminExamListAndSchoolWideSyncWork() throws Exception {
        mockMvc.perform(get("/admin/exams"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("syncedCount", "gatewayName"));

        mockMvc.perform(post("/admin/exams/sync-drpciv").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/exams"));

        assertTrue(drpcivSyncService.getSyncedExamsCount() > 0);
    }

    @Test
    void drpcivEligibilityBookingAndCancellationSeatSyncWorkEndToEnd() {
        Trainee trainee = traineeRepository.findById(1);
        assertNotNull(trainee);

        // Trainee 1 has only 1.5h practical -> not eligible for Practical without demoOverride
        DrpcivExamSyncService.EligibilityReport report = drpcivSyncService.checkEligibility(trainee);
        assertFalse(report.isPracticalHoursMet());
        assertFalse(report.isEligibleForPractical());

        List<DrpcivExamSlot> practicalSlots = drpcivSyncService.getUpcomingSlots("Practical");
        assertFalse(practicalSlots.isEmpty());
        DrpcivExamSlot slot = practicalSlots.getFirst();
        int seatsBefore = slot.getAvailableSeats();

        // Without override -> blocked by eligibility rule
        assertThrows(IllegalStateException.class, () ->
                drpcivSyncService.bookDrpcivSlot(trainee, slot.getDrpcivSlotId(), false));

        // With demoOverride -> books, decrements seat, assigns DRPCIV confirmation code
        Exam booked = drpcivSyncService.bookDrpcivSlot(trainee, slot.getDrpcivSlotId(), true);
        assertNotNull(booked.getExamId());
        assertEquals("SYNCED", booked.getDrpcivSyncStatus());
        assertTrue(booked.getDrpcivConfirmationCode().startsWith("DRPCIV-"));
        assertEquals(seatsBefore - 1, slotRepository.findById(slot.getDrpcivSlotId()).getAvailableSeats());

        // Cancelling restores the seat back to the DRPCIV slot pool
        drpcivSyncService.cancelDrpcivExam(booked.getExamId(), trainee.getTraineeId());
        Exam cancelled = examRepository.findById(booked.getExamId());
        assertEquals("Cancelled", cancelled.getStatus());
        assertEquals("CANCELLED", cancelled.getDrpcivSyncStatus());
        assertEquals(seatsBefore, slotRepository.findById(slot.getDrpcivSlotId()).getAvailableSeats());
    }

    @Test
    void legacyExamStatusCheckConstraintIsUpgradedToAllowCancelled() {
        // Simulate an older DB having a CHECK constraint without 'Cancelled'
        jdbcTemplate.execute("ALTER TABLE Exam ADD CONSTRAINT LEGACY_EXAM_STATUS CHECK (Status IN ('Scheduled', 'Completed', 'Passed', 'Failed'))");

        // Re-running initializer automatically drops the legacy constraint and allows 'Cancelled'
        databaseInitializer.run(new DefaultApplicationArguments());

        Trainee trainee = traineeRepository.findById(2);
        DrpcivExamSlot slot = drpcivSyncService.getUpcomingSlots("Practical").getFirst();
        Exam booked = drpcivSyncService.bookDrpcivSlot(trainee, slot.getDrpcivSlotId(), true);

        assertDoesNotThrow(() -> drpcivSyncService.cancelDrpcivExam(booked.getExamId(), trainee.getTraineeId()));
        assertEquals("Cancelled", examRepository.findById(booked.getExamId()).getStatus());
    }
}
