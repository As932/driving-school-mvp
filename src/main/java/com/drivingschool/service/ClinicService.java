package com.drivingschool.service;

import com.drivingschool.model.ClinicAppointment;
import com.drivingschool.model.PartnerClinic;
import com.drivingschool.repository.ClinicRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Service managing Bucharest partner medical & psychological clinics
 * and trainee DRPCIV dosar certificates (Fisa Medicala & Aviz Psihologic).
 */
@Service
public class ClinicService {

    private final ClinicRepository clinicRepository;

    public ClinicService(ClinicRepository clinicRepository) {
        this.clinicRepository = clinicRepository;
    }

    public List<PartnerClinic> getClinics(String filterType) {
        if (filterType == null || filterType.isBlank() || "ALL".equalsIgnoreCase(filterType)) {
            return clinicRepository.findAllClinics();
        }
        return clinicRepository.findClinicsByType(filterType);
    }

    public List<ClinicAppointment> getTraineeAppointments(Integer traineeId) {
        return clinicRepository.findAppointmentsByTraineeId(traineeId);
    }

    public boolean hasMedicalClearance(Integer traineeId) {
        return clinicRepository.hasCompletedCertificate(traineeId, "Medical");
    }

    public boolean hasPsychologicalClearance(Integer traineeId) {
        return clinicRepository.hasCompletedCertificate(traineeId, "Psychological");
    }

    @Transactional
    public ClinicAppointment bookAppointment(Integer traineeId,
                                             Integer clinicId,
                                             String certificateType,
                                             LocalDate date,
                                             String time) {
        PartnerClinic clinic = clinicRepository.findClinicById(clinicId);
        if (clinic == null) {
            throw new IllegalArgumentException("Selected partner clinic was not found.");
        }
        if (!"Medical".equals(certificateType) && !"Psychological".equals(certificateType)) {
            throw new IllegalArgumentException("Certificate type must be Medical or Psychological.");
        }
        if ("Medical".equals(certificateType) && !clinic.supportsMedical()) {
            throw new IllegalArgumentException(clinic.getClinicName() + " only provides Psychological evaluations.");
        }
        if ("Psychological".equals(certificateType) && !clinic.supportsPsychological()) {
            throw new IllegalArgumentException(clinic.getClinicName() + " only provides Medical certificates.");
        }
        if (date == null || date.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Please choose today or a future date.");
        }
        if (clinicRepository.hasActiveOrCompletedCertificate(traineeId, certificateType)) {
            throw new IllegalArgumentException("You already have a booked or completed " + certificateType + " certificate.");
        }

        ClinicAppointment appt = new ClinicAppointment();
        appt.setTraineeId(traineeId);
        appt.setClinicId(clinicId);
        appt.setCertificateType(certificateType);
        appt.setAppointmentDate(date);
        appt.setAppointmentTime(time != null && !time.isBlank() ? time : "10:00");
        appt.setStatus("Booked");

        Integer id = clinicRepository.saveAppointment(appt);
        appt.setAppointmentId(id);
        appt.setClinicName(clinic.getClinicName());
        return appt;
    }

    @Transactional
    public String markCertificateIssued(Integer appointmentId, Integer traineeId) {
        ClinicAppointment appt = clinicRepository.findAppointmentById(appointmentId);
        if (appt == null || !traineeId.equals(appt.getTraineeId())) {
            throw new IllegalArgumentException("Clinic appointment not found.");
        }
        if (!"Booked".equals(appt.getStatus())) {
            throw new IllegalArgumentException("Only booked appointments can be marked as issued.");
        }

        String prefix = "Medical".equals(appt.getCertificateType()) ? "FISA-MED" : "AVIZ-PSI";
        String code = prefix + "-B-" + LocalDate.now().getYear() + "-" + ThreadLocalRandom.current().nextInt(1000, 9999);
        clinicRepository.updateAppointmentStatus(appointmentId, "Completed", code);
        return code;
    }

    @Transactional
    public void cancelAppointment(Integer appointmentId, Integer traineeId) {
        ClinicAppointment appt = clinicRepository.findAppointmentById(appointmentId);
        if (appt == null || !traineeId.equals(appt.getTraineeId())) {
            throw new IllegalArgumentException("Clinic appointment not found.");
        }
        if (!"Booked".equals(appt.getStatus())) {
            throw new IllegalArgumentException("Only booked appointments can be cancelled.");
        }
        clinicRepository.updateAppointmentStatus(appointmentId, "Cancelled", null);
    }
}
