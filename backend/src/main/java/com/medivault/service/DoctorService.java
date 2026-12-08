package com.medivault.service;

import com.medivault.entity.Consent;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import com.medivault.repository.ConsentRepository;
import com.medivault.repository.MedicalRecordRepository;
import com.medivault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * DoctorService — handles doctor-facing record access with consent enforcement.
 *
 * ACCESS CONTROL FLOW:
 *   1. Doctor requests records for a patient in a specific category
 *   2. DoctorService calls ConsentService.hasActiveConsent()
 *   3. If consent exists and is active → decrypt and return records
 *   4. If NO consent → throw AccessDeniedException → 403 response
 *   5. BOTH outcomes are logged to the audit trail
 *
 * This is the critical enforcement point that ensures the consent model works.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorService {

    private final MedicalRecordRepository medicalRecordRepository;
    private final UserRepository userRepository;
    private final ConsentRepository consentRepository;
    private final ConsentService consentService;
    private final PatientService patientService;
    private final AuditLogService auditLogService;

    /**
     * Get consented records for a patient, accessible by the current doctor.
     *
     * This method ENFORCES consent — it WILL NOT return records if the
     * doctor doesn't have active, unexpired, non-revoked consent.
     *
     * @param doctorUsername  The authenticated doctor's username
     * @param patientId       The patient whose records are requested
     * @param category        The specific record category being requested
     * @return Decrypted records if consent valid; throws exception if not
     */
    @Transactional
    public List<Map<String, Object>> getConsentedRecords(
        String doctorUsername,
        Long patientId,
        MedicalRecord.RecordCategory category
    ) {
        // Load doctor and patient from DB
        User doctor = userRepository.findByUsername(doctorUsername)
            .orElseThrow(() -> new RuntimeException("Doctor not found: " + doctorUsername));
        User patient = userRepository.findById(patientId)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientId));

        // ──── CONSENT ENFORCEMENT ────────────────────────────────────────────
        boolean hasConsent = consentService.hasActiveConsent(patient, doctor, category);

        if (!hasConsent) {
            // Log the DENIED access attempt — critical for audit trail
            auditLogService.log(doctor, "RECORD_ACCESS_DENIED", null, patient, "DENIED",
                String.format("Doctor '%s' attempted to access %s records of patient '%s' — NO ACTIVE CONSENT",
                    doctor.getUsername(), category, patient.getUsername()), false);

            log.warn("DENIED: Doctor '{}' tried to access {} records of patient '{}' without consent",
                doctorUsername, category, patient.getUsername());

            // Throw exception — Spring Security will return 403 Forbidden
            throw new org.springframework.security.access.AccessDeniedException(
                "Access denied: No active consent for category " + category +
                " for patient " + patient.getFullName()
            );
        }
        // ─────────────────────────────────────────────────────────────────────

        // Consent is valid — fetch and decrypt the NON-DELETED records
        List<MedicalRecord> records =
            medicalRecordRepository.findByPatientAndCategoryAndDeletedFalseOrderByUploadTimestampDesc(patient, category);


        // Log EACH successful access
        for (MedicalRecord record : records) {
            auditLogService.log(doctor, "RECORD_ACCESS_GRANTED", record, patient, "SUCCESS",
                String.format("Doctor '%s' accessed record id=%d (%s) of patient '%s'",
                    doctor.getUsername(), record.getId(), category, patient.getUsername()), false);
        }

        log.info("Doctor '{}' accessed {} {} records of patient '{}'",
            doctorUsername, records.size(), category, patient.getUsername());

        // Decrypt and return
        return records.stream()
            .map(r -> patientService.decryptRecord(r))
            .collect(Collectors.toList());
    }

    /**
     * Get all doctors in the system (for patient consent grant UI).
     * Patients need to see available doctors to grant consent.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllDoctors() {
        return userRepository.findAll().stream()
            .filter(u -> u.getRole() == User.Role.DOCTOR)
            .map(d -> Map.of(
                "id", (Object) d.getId(),
                "fullName", d.getFullName(),
                "username", d.getUsername(),
                "specialty", d.getSpecialty() != null ? d.getSpecialty() : "General"
            ))
            .collect(Collectors.toList());
    }

    // ─── File Result record (returned by serveRecordFile) ────────────────────

    /**
     * Immutable result object for file download: resource + MIME type + display filename.
     */
    public record FileResult(
        org.springframework.core.io.Resource resource,
        String mimeType,
        String filename
    ) {}

    /**
     * Returns the filesystem path and decrypted title of a record's attached file,
     * after verifying the calling doctor has active consent.
     * Used by the PDF summarization endpoint — the path is passed to the Python service
     * and NEVER returned to the browser.
     *
     * @param doctorUsername The authenticated doctor's username
     * @param recordId       The medical record to retrieve file info for
     * @return Map with keys: filePath (String), title (String)
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getRecordFileInfo(String doctorUsername, Long recordId) {
        User doctor = userRepository.findByUsername(doctorUsername)
            .orElseThrow(() -> new RuntimeException("Doctor not found: " + doctorUsername));

        MedicalRecord record = medicalRecordRepository.findById(recordId)
            .orElseThrow(() -> new RuntimeException("Record not found: " + recordId));

        User patient = record.getPatient();
        boolean hasConsent = consentService.hasActiveConsent(patient, doctor, record.getCategory());
        if (!hasConsent) {
            auditLogService.log(doctor, "FILE_ACCESS_DENIED", record, patient, "DENIED",
                String.format("Doctor '%s' tried to summarize PDF from record id=%d — NO CONSENT",
                    doctorUsername, recordId), false);
            throw new org.springframework.security.access.AccessDeniedException(
                "Access denied: No active consent for this record");
        }

        if (record.getFilePath() == null || record.getFilePath().isBlank()) {
            throw new IllegalStateException("This record has no attached file");
        }

        // Decrypt the title for display in the summary
        String title;
        try {
            title = patientService.decryptRecord(record).get("title").toString();
        } catch (Exception e) {
            title = "Medical Document";
        }

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("filePath", record.getFilePath());
        result.put("title", title);
        return result;
    }

    /**
     * Serve the file attached to a medical record — CONSENT-GATED.
     *
     * SECURITY:
     *   1. Loads the record by ID.
     *   2. Checks that the calling doctor has ACTIVE consent for the record's
     *      patient + category before returning any bytes.
     *   3. Writes an audit log entry for every access attempt (granted or denied).
     *   4. The filesystem path is NEVER returned to the client — only the bytes.
     *
     * @param doctorUsername The authenticated doctor's username
     * @param recordId       The medical record whose file is requested
     * @return FileResult with Resource, MIME type, and display filename
     * @throws AccessDeniedException if no active consent
     * @throws IllegalStateException if the record has no attached file
     */
    @Transactional
    public FileResult serveRecordFile(String doctorUsername, Long recordId) throws Exception {
        User doctor = userRepository.findByUsername(doctorUsername)
            .orElseThrow(() -> new RuntimeException("Doctor not found: " + doctorUsername));

        MedicalRecord record = medicalRecordRepository.findById(recordId)
            .orElseThrow(() -> new RuntimeException("Record not found: " + recordId));

        // ── CONSENT CHECK ─────────────────────────────────────────────────────
        User patient = record.getPatient();
        boolean hasConsent = consentService.hasActiveConsent(patient, doctor, record.getCategory());

        if (!hasConsent) {
            auditLogService.log(doctor, "FILE_ACCESS_DENIED", record, patient, "DENIED",
                String.format("Doctor '%s' tried to download file from record id=%d — NO ACTIVE CONSENT",
                    doctorUsername, recordId), false);
            throw new org.springframework.security.access.AccessDeniedException(
                "Access denied: No active consent to view this file");
        }

        // ── RECORD HAS FILE? ──────────────────────────────────────────────────
        if (record.getFilePath() == null || record.getFilePath().isBlank()) {
            throw new IllegalStateException("This record has no attached file");
        }

        // ── SERVE FILE ────────────────────────────────────────────────────────
        java.nio.file.Path filePath = java.nio.file.Paths.get(record.getFilePath());
        if (!java.nio.file.Files.exists(filePath)) {
            throw new java.io.FileNotFoundException(
                "File not found on server: " + record.getOriginalFilename());
        }

        String originalName = record.getOriginalFilename() != null
            ? record.getOriginalFilename() : "attachment";

        String mimeType = resolveMimeType(originalName);

        auditLogService.log(doctor, "FILE_ACCESS_GRANTED", record, patient, "SUCCESS",
            String.format("Doctor '%s' downloaded file '%s' from record id=%d",
                doctorUsername, originalName, recordId), false);

        log.info("Doctor '{}' served file '{}' from record id={}",
            doctorUsername, originalName, recordId);

        return new FileResult(
            new org.springframework.core.io.FileSystemResource(filePath),
            mimeType,
            originalName
        );
    }

    /** Map file extension to MIME type. */
    private String resolveMimeType(String filename) {
        if (filename == null) return "application/octet-stream";
        String lower = filename.toLowerCase();
        if (lower.endsWith(".pdf"))  return "application/pdf";
        if (lower.endsWith(".png"))  return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".doc"))  return "application/msword";
        if (lower.endsWith(".docx"))
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return "application/octet-stream";
    }
}
