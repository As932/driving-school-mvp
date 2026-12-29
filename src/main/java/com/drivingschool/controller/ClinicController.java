package com.drivingschool.controller;

import com.drivingschool.model.AppUser;
import com.drivingschool.model.ClinicAppointment;
import com.drivingschool.model.PartnerClinic;
import com.drivingschool.model.Trainee;
import com.drivingschool.repository.AppUserRepository;
import com.drivingschool.repository.TraineeRepository;
import com.drivingschool.service.ClinicService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;

/**
 * Controller for Bucharest Partner Medical & Psychological Clinics (Clinici si cabinete psihologice).
 */
@Controller
@RequestMapping("/trainee/clinics")
public class ClinicController {

    private final ClinicService clinicService;
    private final AppUserRepository appUserRepository;
    private final TraineeRepository traineeRepository;

    public ClinicController(ClinicService clinicService,
                            AppUserRepository appUserRepository,
                            TraineeRepository traineeRepository) {
        this.clinicService = clinicService;
        this.appUserRepository = appUserRepository;
        this.traineeRepository = traineeRepository;
    }

    private Trainee findTrainee(Authentication authentication) {
        AppUser user = appUserRepository.findByUsername(authentication.getName());
        if (user == null) return null;
        return traineeRepository.findAll().stream()
                .filter(t -> t.getUserId() != null && t.getUserId().equals(user.getUserId()))
                .findFirst()
                .orElse(null);
    }

    @GetMapping
    public String listClinics(@RequestParam(required = false, defaultValue = "ALL") String type,
                              Authentication authentication,
                              Model model) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) {
            model.addAttribute("errorMessage", "Trainee profile not found");
            return "error";
        }

        List<PartnerClinic> clinics = clinicService.getClinics(type);
        List<ClinicAppointment> appointments = clinicService.getTraineeAppointments(trainee.getTraineeId());
        boolean medicalCleared = clinicService.hasMedicalClearance(trainee.getTraineeId());
        boolean psychCleared = clinicService.hasPsychologicalClearance(trainee.getTraineeId());

        model.addAttribute("trainee", trainee);
        model.addAttribute("clinics", clinics);
        model.addAttribute("appointments", appointments);
        model.addAttribute("medicalCleared", medicalCleared);
        model.addAttribute("psychCleared", psychCleared);
        model.addAttribute("selectedType", type);
        model.addAttribute("defaultDate", LocalDate.now().plusDays(2));

        return "trainee/clinics";
    }

    @PostMapping("/book")
    public String bookAppointment(@RequestParam Integer clinicId,
                                  @RequestParam String certificateType,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate appointmentDate,
                                  @RequestParam(defaultValue = "10:00") String appointmentTime,
                                  Authentication authentication,
                                  RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        try {
            ClinicAppointment appt = clinicService.bookAppointment(
                    trainee.getTraineeId(), clinicId, certificateType, appointmentDate, appointmentTime);
            redirectAttributes.addFlashAttribute("successMessage",
                    appt.getCertificateType() + " appointment booked at " + appt.getClinicName()
                            + " for " + appointmentDate + " at " + appointmentTime + "!");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trainee/clinics";
    }

    @PostMapping("/{id}/complete")
    public String markCertificateIssued(@PathVariable Integer id,
                                        Authentication authentication,
                                        RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        try {
            String code = clinicService.markCertificateIssued(id, trainee.getTraineeId());
            redirectAttributes.addFlashAttribute("successMessage",
                    "Certificate issued (" + code + ") and synced to your DRPCIV exam dosar!");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trainee/clinics";
    }

    @PostMapping("/{id}/cancel")
    public String cancelAppointment(@PathVariable Integer id,
                                    Authentication authentication,
                                    RedirectAttributes redirectAttributes) {
        Trainee trainee = findTrainee(authentication);
        if (trainee == null) return "redirect:/login";

        try {
            clinicService.cancelAppointment(id, trainee.getTraineeId());
            redirectAttributes.addFlashAttribute("successMessage", "Clinic appointment cancelled.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trainee/clinics";
    }
}
