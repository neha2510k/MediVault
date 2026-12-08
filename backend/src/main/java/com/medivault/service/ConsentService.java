package com.medivault.service;

import com.medivault.entity.Consent;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import com.medivault.repository.ConsentRepository;
import com.medivault.repository.UserRepository;
import com.medivault.repository.MedicalRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * ConsentService — manages the patient consent lifecycle:
 *   grant → active → (expire OR revoke) → inactive
 *
 * CONSENT ENFORCEMENT:
 *   This service is the gatekeeper. Before a doctor can view any record,
 *   ConsentService.hasActiveConsent() is called. If it returns false,
 *   the request is rejected and the denial is logged in the audit trail.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsentService {

    private final ConsentRepository consentRepository;
    private final UserRepository userRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final AuditLogService auditLogService;

    /**
     * Grant consent to a doctor for a specific record category and time window.
     *
     * @param patientUsername The patient granting consent
     * @param doctorId        The doctor receiving consent
     * @param category        Which record category the doctor can access
     * @param validFrom       Start of the consent window
     * @param validUntil      End of the consent window
     * @return The saved Consent entity
     */
    @Transactional
    public Consent grantConsent(
        String patientUsername,
        Long doctorId,
        MedicalRecord.RecordCategory category,
        LocalDateTime validFrom,
        LocalDateTime validUntil
    ) {
        // Load patient and doctor from DB
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found"));
        User doctor = userRepository.findById(doctorId)
            .orElseThrow(() -> new RuntimeException("Doctor not found with id: " + doctorId));

        // Validate the doctor is actually a DOCTOR
        if (doctor.getRole() != User.Role.DOCTOR) {
            throw new RuntimeException("Target user is not a doctor");
        }

        // Validate time window
        if (!validUntil.isAfter(validFrom)) {
            throw new RuntimeException("validUntil must be after validFrom");
        }

        // Build and save the consent
        Consent consent = Consent.builder()
            .patient(patient)
            .doctor(doctor)
            .recordCategory(category)
            .validFrom(validFrom)
            .validUntil(validUntil)
            .build();

        Consent saved = consentRepository.save(consent);

        log.info("Patient '{}' granted consent to doctor '{}' for category {} until {}",
            patientUsername, doctor.getUsername(), category, validUntil);

        // Audit log the consent grant
        auditLogService.log(patient, "CONSENT_GRANTED", null, doctor, "SUCCESS",
            String.format("Consent granted to Dr. %s for %s until %s",
                doctor.getFullName(), category, validUntil), false);

        return saved;
    }

    /**
     * Revoke an existing consent — patient can revoke at any time.
     *
     * @param patientUsername The patient revoking consent
     * @param consentId       The ID of the consent to revoke
     */
    @Transactional
    public void revokeConsent(String patientUsername, Long consentId) {
        Consent consent = consentRepository.findById(consentId)
            .orElseThrow(() -> new RuntimeException("Consent not found: " + consentId));

        // Security check: only the owning patient can revoke their consent
        if (!consent.getPatient().getUsername().equals(patientUsername)) {
            throw new RuntimeException("Unauthorized: you can only revoke your own consents");
        }

        // Soft-revoke: set revokedAt timestamp and mark inactive
        consent.setRevokedAt(LocalDateTime.now());
        consent.setActive(false);
        consentRepository.save(consent);

        log.info("Patient '{}' revoked consent id={}", patientUsername, consentId);

        // Audit log the revocation
        User patient = consent.getPatient();
        auditLogService.log(patient, "CONSENT_REVOKED", null, consent.getDoctor(), "SUCCESS",
            String.format("Consent revoked for Dr. %s, category %s",
                consent.getDoctor().getFullName(), consent.getRecordCategory()), false);
    }

    /**
     * Check if a doctor has active consent to view a specific category
     * of a specific patient's records RIGHT NOW.
     *
     * This is the core access control check — called in DoctorService.
     *
     * ACTIVE = isActive=true AND revokedAt IS NULL
     *         AND validFrom <= NOW <= validUntil
     *
     * @return true if consent is active and valid at this moment
     */
    @Transactional(readOnly = true)
    public boolean hasActiveConsent(User patient, User doctor, MedicalRecord.RecordCategory category) {
        return consentRepository.findActiveConsent(patient, doctor, category, LocalDateTime.now())
            .isPresent();
    }

    /**
     * Get all consents (active and historical) for a patient.
     * Used in the patient dashboard consent management UI.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMyConsents(String patientUsername) {
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found"));

        return consentRepository.findByPatientOrderByGrantedAtDesc(patient)
            .stream()
            .map(c -> Map.of(
                "id", (Object) c.getId(),
                "doctorId", c.getDoctor().getId(),
                "doctorName", c.getDoctor().getFullName(),
                "doctorSpecialty", c.getDoctor().getSpecialty() != null ? c.getDoctor().getSpecialty() : "",
                "category", c.getRecordCategory().name(),
                "validFrom", c.getValidFrom().toString(),
                "validUntil", c.getValidUntil().toString(),
                "isActive", c.isActive() && c.getRevokedAt() == null && c.getValidUntil().isAfter(LocalDateTime.now()),
                "revokedAt", c.getRevokedAt() != null ? c.getRevokedAt().toString() : ""
            ))
            .collect(Collectors.toList());
    }

    /**
     * Get all consents visible to a doctor (their access permissions).
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getDoctorConsents(String doctorUsername) {
        User doctor = userRepository.findByUsername(doctorUsername)
            .orElseThrow(() -> new RuntimeException("Doctor not found"));

        return consentRepository.findByDoctorOrderByGrantedAtDesc(doctor)
            .stream()
            .map(c -> Map.of(
                "id", (Object) c.getId(),
                "patientId", c.getPatient().getId(),
                "patientName", c.getPatient().getFullName(),
                "category", c.getRecordCategory().name(),
                "validFrom", c.getValidFrom().toString(),
                "validUntil", c.getValidUntil().toString(),
                "isActive", c.isActive() && c.getRevokedAt() == null && c.getValidUntil().isAfter(LocalDateTime.now())
            ))
            .collect(Collectors.toList());
    }
}
