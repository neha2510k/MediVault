package com.medivault.service;

import com.medivault.entity.EmergencyQrToken;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import com.medivault.repository.EmergencyQrTokenRepository;
import com.medivault.repository.MedicalRecordRepository;
import com.medivault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * EmergencyQrService — the core logic for the QR-based emergency access system.
 *
 * TWO SCAN MODES (for viva):
 * ─────────────────────────────────────────────────────────────────
 * 1. CRITICAL INFO (instant, no approval):
 *    Scanning doctor gets the patient's GENERAL_CHECKUP records decrypted
 *    immediately. This is meant for blood group, allergies, emergency contacts
 *    which live in GENERAL_CHECKUP notes. Logged as QR_CRITICAL_ACCESS with
 *    isBreakGlass=true so it stands out in the audit trail.
 *
 * 2. FULL ACCESS REQUEST (requires dual-admin approval):
 *    Scanning doctor gets back the patient's ID + name, which auto-fills the
 *    break-glass request form. The doctor still needs to submit a reason, and
 *    a second admin must approve before full record access is granted.
 *    Logged as QR_FULL_ACCESS_REQUESTED with isBreakGlass=true.
 *
 * TOKEN SECURITY:
 *   UUID v4 = 122 bits of entropy → 2^122 possible values.
 *   At 1 billion guesses/second it would take ~5×10^19 years to brute-force.
 *   Each token expires in 24 hours. Patients can regenerate at any time.
 * ─────────────────────────────────────────────────────────────────
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmergencyQrService {

    private final EmergencyQrTokenRepository qrTokenRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final PatientService patientService;

    // ─────────────────────────────────────────────────────────────
    // TOKEN GENERATION
    // ─────────────────────────────────────────────────────────────

    /**
     * Generate (or refresh) the emergency QR token for the authenticated patient.
     *
     * Logic:
     *   1. If patient already has a valid active token AND it was generated within
     *      the last hour, return the existing token (avoid unnecessary regeneration).
     *   2. Otherwise, deactivate all old tokens and issue a fresh UUID token.
     *
     * @param patientUsername The authenticated patient's username
     * @return Map with token string, expiresAt, and isNew flag
     */
    @Transactional
    public Map<String, Object> generateOrRefreshToken(String patientUsername) {
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientUsername));

        // Check if an active, fresh token already exists (< 1 hour old)
        // If so, return it without regenerating — reduces unnecessary token churn
        var existingOpt = qrTokenRepository.findActiveByPatient(patient);
        if (existingOpt.isPresent()) {
            EmergencyQrToken existing = existingOpt.get();
            if (existing.isValid() &&
                existing.getCreatedAt().isAfter(LocalDateTime.now().minusHours(1))) {
                // Return the existing token (still fresh)
                return buildTokenResponse(existing, false);
            }
        }

        // Deactivate any old tokens (enforce one-active-token-per-patient)
        qrTokenRepository.deactivateAllForPatient(patient);

        // Generate a new UUID token and store it
        String tokenString = UUID.randomUUID().toString();
        EmergencyQrToken newToken = EmergencyQrToken.builder()
            .patient(patient)
            .token(tokenString)
            .active(true)
            .build();
        // prePersist() will set createdAt and expiresAt (24h)
        EmergencyQrToken saved = qrTokenRepository.save(newToken);

        log.info("Emergency QR token generated for patient '{}'", patientUsername);
        return buildTokenResponse(saved, true);
    }

    // ─────────────────────────────────────────────────────────────
    // SCAN MODE 1: CRITICAL INFO (instant, no approval needed)
    // ─────────────────────────────────────────────────────────────

    /**
     * Scan the QR token and return ONLY critical emergency information.
     *
     * Returns the patient's GENERAL_CHECKUP records (decrypted), which should
     * contain blood group, known allergies, and emergency contact details.
     * This access is INSTANT — no admin approval needed.
     *
     * Every call is logged with:
     *   actionType = "QR_CRITICAL_ACCESS"
     *   isBreakGlass = true
     *   outcome = "SUCCESS"
     *
     * @param token          The UUID token scanned from the QR code
     * @param scannerUsername The doctor/admin scanning the QR
     * @return Critical info map with patient name, and decrypted critical records
     */
    @Transactional
    public Map<String, Object> scanCriticalInfo(String token, String scannerUsername) {
        // Validate the token
        EmergencyQrToken qrToken = validateToken(token);
        User patient = qrToken.getPatient();

        User scanner = userRepository.findByUsername(scannerUsername)
            .orElseThrow(() -> new RuntimeException("Scanner not found: " + scannerUsername));

        // Fetch GENERAL_CHECKUP records — these should contain critical info
        // (blood group, allergies, emergency contact) as entered by the patient
        // Uses AndDeletedFalse to exclude soft-deleted records (consistent with other queries)
        List<MedicalRecord> criticalRecords = medicalRecordRepository
            .findByPatientAndCategoryAndDeletedFalseOrderByUploadTimestampDesc(patient, MedicalRecord.RecordCategory.GENERAL_CHECKUP);

        // Decrypt each critical record
        List<Map<String, Object>> decryptedRecords = criticalRecords.stream()
            .map(r -> patientService.decryptRecord(r))
            .collect(Collectors.toList());

        // AUDIT: Log this emergency access — isBreakGlass=true flags it visually in the UI
        auditLogService.log(
            scanner,
            "QR_CRITICAL_ACCESS",
            null,
            patient,
            "SUCCESS",
            String.format("🚨 EMERGENCY QR SCAN: '%s' accessed critical info of patient '%s' via QR code. " +
                "Token: %s. Records returned: %d GENERAL_CHECKUP entries.",
                scanner.getUsername(),
                patient.getFullName(),
                token.substring(0, 8) + "...",  // Partial token in log (don't log full token)
                criticalRecords.size()),
            true  // isBreakGlass = true — critical flag in audit trail
        );

        log.warn("QR CRITICAL ACCESS: '{}' scanned QR for patient '{}'",
            scannerUsername, patient.getUsername());

        // Build response
        Map<String, Object> response = new HashMap<>();
        response.put("mode", "CRITICAL_INFO");
        response.put("patientId", patient.getId());
        response.put("patientName", patient.getFullName());
        response.put("accessType", "EMERGENCY_QR_INSTANT");
        response.put("warning", "⚠️ EMERGENCY ACCESS — This access is logged and flagged in the audit trail.");
        response.put("criticalRecords", decryptedRecords);
        response.put("recordCount", decryptedRecords.size());
        response.put("note", decryptedRecords.isEmpty()
            ? "No GENERAL_CHECKUP records found. Patient has not uploaded critical health summary."
            : "Showing GENERAL_CHECKUP records containing patient's critical health information.");
        response.put("scannedAt", LocalDateTime.now().toString());
        return response;
    }

    // ─────────────────────────────────────────────────────────────
    // SCAN MODE 2: FULL ACCESS REQUEST (triggers break-glass flow)
    // ─────────────────────────────────────────────────────────────

    /**
     * Scan the QR token to get the patient ID for pre-filling a break-glass request.
     *
     * This mode does NOT grant access to records. Instead, it returns the patient's
     * identity so the scanner can submit a break-glass request (which still requires
     * a second admin to approve before any records are visible).
     *
     * Every call is logged with:
     *   actionType = "QR_FULL_ACCESS_REQUESTED"
     *   isBreakGlass = true
     *
     * @param token          The UUID token scanned from the QR code
     * @param scannerUsername The doctor/admin scanning the QR
     * @return Map with patientId, patientName (to pre-fill the break-glass form)
     */
    @Transactional
    public Map<String, Object> scanForFullAccess(String token, String scannerUsername) {
        // Validate the token
        EmergencyQrToken qrToken = validateToken(token);
        User patient = qrToken.getPatient();

        User scanner = userRepository.findByUsername(scannerUsername)
            .orElseThrow(() -> new RuntimeException("Scanner not found: " + scannerUsername));

        // AUDIT: Log the full-access request initiation
        auditLogService.log(
            scanner,
            "QR_FULL_ACCESS_REQUESTED",
            null,
            patient,
            "SUCCESS",
            String.format("🚨 EMERGENCY QR FULL ACCESS: '%s' initiated full break-glass request " +
                "for patient '%s' via QR scan. Token: %s. Dual-admin approval still required.",
                scanner.getUsername(),
                patient.getFullName(),
                token.substring(0, 8) + "..."),
            true  // isBreakGlass = true
        );

        log.warn("QR FULL ACCESS REQUESTED: '{}' requesting full break-glass for patient '{}'",
            scannerUsername, patient.getUsername());

        // Return the patient info for pre-filling the break-glass form
        Map<String, Object> response = new HashMap<>();
        response.put("mode", "FULL_ACCESS_REQUEST");
        response.put("patientId", patient.getId());
        response.put("patientName", patient.getFullName());
        response.put("accessType", "EMERGENCY_QR_BREAK_GLASS");
        response.put("warning", "⚠️ Full access requires dual-admin approval. Submit a break-glass request with clinical justification.");
        response.put("instruction", "Use the patient ID below to submit a break-glass request. A second hospital admin must approve before you can view full records.");
        response.put("scannedAt", LocalDateTime.now().toString());
        return response;
    }

    // ─────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────

    /**
     * Validate a token string — checks existence, active flag, and expiry.
     * Throws a RuntimeException (→ 400/403) if the token is invalid.
     */
    private EmergencyQrToken validateToken(String token) {
        EmergencyQrToken qrToken = qrTokenRepository.findByToken(token)
            .orElseThrow(() -> new RuntimeException("Invalid QR token — no matching token found."));

        if (!qrToken.isActive()) {
            throw new RuntimeException("This QR token has been revoked. Ask the patient to regenerate their QR code.");
        }
        if (!qrToken.isValid()) {
            throw new RuntimeException("QR token has expired (24-hour limit). Ask the patient to regenerate their QR code.");
        }
        return qrToken;
    }

    private Map<String, Object> buildTokenResponse(EmergencyQrToken token, boolean isNew) {
        Map<String, Object> response = new HashMap<>();
        response.put("token", token.getToken());
        response.put("expiresAt", token.getExpiresAt().toString());
        response.put("createdAt", token.getCreatedAt().toString());
        response.put("isNew", isNew);
        response.put("patientId", token.getPatient().getId());
        response.put("patientName", token.getPatient().getFullName());
        return response;
    }
}
