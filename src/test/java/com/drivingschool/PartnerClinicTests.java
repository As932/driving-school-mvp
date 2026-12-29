package com.drivingschool;

import com.drivingschool.model.ClinicAppointment;
import com.drivingschool.model.Trainee;
import com.drivingschool.repository.TraineeRepository;
import com.drivingschool.service.ClinicService;
import com.drivingschool.service.DrpcivExamSyncService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test_clinics;DB_CLOSE_DELAY=-1"
})
class PartnerClinicTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClinicService clinicService;

    @Autowired
    private DrpcivExamSyncService drpcivSyncService;

    @Autowired
    private TraineeRepository traineeRepository;

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void traineeClinicsPageRendersCleanly() throws Exception {
        mockMvc.perform(get("/trainee/clinics"))
                .andExpect(status().isOk())
                .andExpect(view().name("trainee/clinics"))
                .andExpect(model().attributeExists("clinics", "appointments", "medicalCleared", "psychCleared"));
        mockMvc.perform(get("/trainee/clinics?type=Psychological")).andExpect(status().isOk());
    }

    @Test
    void bookingAndIssuingPsychCertificateCompletesDrpcivDosar() {
        Trainee trainee = traineeRepository.findById(1);
        assertNotNull(trainee);

        // Trainee 1 starts with Medical cleared, Psych pending
        assertTrue(clinicService.hasMedicalClearance(1));
        assertFalse(clinicService.hasPsychologicalClearance(1));
        assertFalse(drpcivSyncService.checkEligibility(trainee).isDosarComplete());

        // Book Psychological evaluation at Partner Clinic #3 (PsihoDrive)
        ClinicAppointment appt = clinicService.bookAppointment(1, 3, "Psychological", LocalDate.now().plusDays(2), "10:30");
        assertNotNull(appt.getAppointmentId());

        // Mark certificate issued -> DRPCIV dosar becomes complete!
        String code = clinicService.markCertificateIssued(appt.getAppointmentId(), 1);
        assertTrue(code.startsWith("AVIZ-PSI-"));
        assertTrue(clinicService.hasPsychologicalClearance(1));
        assertTrue(drpcivSyncService.checkEligibility(trainee).isDosarComplete());
    }
}
