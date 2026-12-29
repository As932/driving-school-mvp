package com.drivingschool;

import com.drivingschool.model.AvailabilitySlot;
import com.drivingschool.model.Instructor;
import com.drivingschool.model.InstructorChangeRequest;
import com.drivingschool.model.InstructorReview;
import com.drivingschool.model.Session;
import com.drivingschool.model.Trainee;
import com.drivingschool.repository.AvailabilityRepository;
import com.drivingschool.repository.SessionRepository;
import com.drivingschool.repository.TraineeRepository;
import com.drivingschool.service.BookingService;
import com.drivingschool.service.InstructorReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test_driving_school;DB_CLOSE_DELAY=-1"
})
class MvpIterationOneTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private InstructorReviewService reviewService;

    @Autowired
    private AvailabilityRepository availabilityRepository;

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private TraineeRepository traineeRepository;

    @Test
    void seededUsersCanAuthenticateWithBCrypt() throws Exception {
        mockMvc.perform(formLogin("/login").user("stanciu.andreea").password("password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));

        mockMvc.perform(formLogin("/login").user("popescu.marian").password("password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));

        mockMvc.perform(formLogin("/login").user("admin").password("password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void traineePagesRenderCleanly() throws Exception {
        mockMvc.perform(get("/trainee/dashboard")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/book")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/book?scope=all")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/sessions")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/instructors")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/instructors?transmission=Automatic&sort=rating")).andExpect(status().isOk());
        mockMvc.perform(get("/trainee/instructors/3")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "popescu.marian", roles = "INSTRUCTOR")
    void instructorPagesRenderCleanly() throws Exception {
        mockMvc.perform(get("/instructor/dashboard")).andExpect(status().isOk());
        mockMvc.perform(get("/instructor/availability")).andExpect(status().isOk());
        mockMvc.perform(get("/instructor/schedule")).andExpect(status().isOk());
        mockMvc.perform(get("/instructor/reviews")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminInstructorListRendersRatingsCleanly() throws Exception {
        mockMvc.perform(get("/admin/instructors")).andExpect(status().isOk());
    }

    @Test
    void selfServiceBookingAndCancellationLifecycleWorks() {
        LocalDate futureDate = LocalDate.now().plusDays(15);
        Integer slotId = bookingService.createAvailabilitySlot(3, futureDate, LocalTime.of(10, 0), 90, "Test parking slot");
        assertNotNull(slotId);

        // Overlapping slot by same instructor should be rejected
        assertThrows(IllegalArgumentException.class, () ->
                bookingService.createAvailabilitySlot(3, futureDate, LocalTime.of(10, 30), 60, "Overlap"));

        // Trainee 1 books the slot
        Integer sessionId = bookingService.bookSlot(slotId, 1);
        assertNotNull(sessionId);

        AvailabilitySlot bookedSlot = availabilityRepository.findById(slotId);
        assertTrue(Boolean.TRUE.equals(bookedSlot.getIsBooked()));
        assertEquals(sessionId, bookedSlot.getSessionId());

        // Second trainee cannot book the same slot
        assertThrows(IllegalArgumentException.class, () -> bookingService.bookSlot(slotId, 2));

        // Trainee 1 cancels the session -> slot reopens
        bookingService.cancelSessionByTrainee(sessionId, 1);
        Session cancelled = sessionRepository.findById(sessionId);
        assertEquals("Cancelled", cancelled.getStatus());

        AvailabilitySlot reopened = availabilityRepository.findById(slotId);
        assertFalse(Boolean.TRUE.equals(reopened.getIsBooked()));
        assertNull(reopened.getSessionId());

        // Trainee 1 rebooks the exact same slot -> reactivates session cleanly (no duplicate Cancelled row)
        Integer rebookedSessionId = bookingService.bookSlot(slotId, 1);
        assertEquals(sessionId, rebookedSessionId);
        assertEquals("Scheduled", sessionRepository.findById(rebookedSessionId).getStatus());

        long matchingRows = sessionRepository.findByTraineeId(1).stream()
                .filter(s -> s.getStartDateTime().equals(reopened.getStartDateTime()) && Integer.valueOf(3).equals(s.getInstructorId()))
                .count();
        assertEquals(1, matchingRows, "Rebooking the same slot should not create duplicate rows");

        // Trainee 1 can cancel the rebooked lesson a second time cleanly
        bookingService.cancelSessionByTrainee(rebookedSessionId, 1);
        assertEquals("Cancelled", sessionRepository.findById(rebookedSessionId).getStatus());
        assertFalse(Boolean.TRUE.equals(availabilityRepository.findById(slotId).getIsBooked()));

        // Instructor deletes the unbooked slot cleanly
        bookingService.deleteAvailabilitySlot(slotId, 3);
        assertNull(availabilityRepository.findById(slotId));
    }

    @Test
    void instructorDirectSessionHidesOverlappingAvailabilitySlotFromTrainees() {
        LocalDate date = LocalDate.now().plusDays(18);
        Integer slotId = bookingService.createAvailabilitySlot(3, date, LocalTime.of(13, 0), 90, "City drive");

        // Slot is visible to trainees before any lesson is scheduled
        assertTrue(bookingService.getAvailableSlotsForInstructor(3).stream()
                .anyMatch(s -> slotId.equals(s.getSlotId())));

        // Instructor schedules a direct lesson overlapping that exact slot
        Integer directSessionId = bookingService.createDirectSessionByInstructor(3, 1, date, LocalTime.of(13, 0), 90);

        // Slot must NO LONGER appear as available to trainees
        assertFalse(bookingService.getAvailableSlotsForInstructor(3).stream()
                .anyMatch(s -> slotId.equals(s.getSlotId())));
        assertFalse(bookingService.getAllAvailableSlots().stream()
                .anyMatch(s -> slotId.equals(s.getSlotId())));

        // Cancelling the direct session automatically reopens the slot for trainees
        bookingService.cancelSessionByInstructor(directSessionId, 3);
        assertTrue(bookingService.getAvailableSlotsForInstructor(3).stream()
                .anyMatch(s -> slotId.equals(s.getSlotId())));
    }

    @Test
    void instructorSelectionAndReviewFlowWorks() {
        List<Instructor> ranked = reviewService.getDirectoryInstructors("ALL", "rating");
        assertFalse(ranked.isEmpty());
        assertTrue(ranked.getFirst().isTopRated());

        Trainee trainee = traineeRepository.findById(1);
        assertNotNull(trainee);

        // Trainee 1 is assigned to instructor 3 -> can review instructor 3
        assertTrue(reviewService.canTraineeReviewInstructor(trainee, 3));
        reviewService.submitReview(trainee, 3, 5, "Excellent driving lessons!");
        InstructorReview saved = reviewService.getReviewByTrainee(3, 1);
        assertNotNull(saved);
        assertEquals(5, saved.getRating());

        // Update existing review (no duplicate)
        reviewService.submitReview(trainee, 3, 4, "Updated review comment");
        InstructorReview updated = reviewService.getReviewByTrainee(3, 1);
        assertEquals(4, updated.getRating());
        assertEquals("Updated review comment", updated.getComment());

        // Trainee requests instructor change -> AssignedInstructorID must NOT change until Admin approves
        InstructorChangeRequest req = reviewService.requestInstructorChange(trainee, 2, "Prefer automatic car");
        assertEquals("PENDING", req.getStatus());
        assertEquals(3, traineeRepository.findById(1).getAssignedInstructorId());

        // Only Admin approving the request reassigns the instructor
        reviewService.approveInstructorChangeRequest(req.getRequestId());
        assertEquals(2, traineeRepository.findById(1).getAssignedInstructorId());
    }
}
