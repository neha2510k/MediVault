package com.medivault.controller;

import com.medivault.dto.ConsentRequest;
import com.medivault.service.ConsentService;
import com.medivault.service.DoctorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * ConsentController — endpoints for patient consent management.
 *
 * Patients grant/revoke consent from here.
 * Doctors list their available consents.
 */
@RestController
@RequestMapping("/api/consent")
@RequiredArgsConstructor
public class ConsentController {

    private final ConsentService consentService;
    private final DoctorService doctorService;

    /**
     * POST /api/consent/grant
     * Patient grants a doctor access to a record category for a time window.
     *
     * Body: { doctorId, recordCategory, validFrom, validUntil }
     */
    @PostMapping("/grant")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Map<String, Object>> grantConsent(
        Authentication authentication,
        @Valid @RequestBody ConsentRequest request
    ) {
        var consent = consentService.grantConsent(
            authentication.getName(),
            request.getDoctorId(),
            request.getRecordCategory(),
            request.getValidFrom(),
            request.getValidUntil()
        );

        return ResponseEntity.ok(Map.of(
            "message", "Consent granted successfully",
            "consentId", consent.getId(),
            "category", consent.getRecordCategory().name(),
            "validUntil", consent.getValidUntil().toString()
        ));
    }

    /**
     * DELETE /api/consent/{consentId}
     * Patient revokes a consent grant.
     */
    @DeleteMapping("/{consentId}")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Map<String, String>> revokeConsent(
        Authentication authentication,
        @PathVariable Long consentId
    ) {
        consentService.revokeConsent(authentication.getName(), consentId);
        return ResponseEntity.ok(Map.of("message", "Consent revoked successfully"));
    }

    /**
     * GET /api/consent/mine
     * Patient views all their consents (active and historical).
     */
    @GetMapping("/mine")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<List<Map<String, Object>>> getMyConsents(Authentication authentication) {
        return ResponseEntity.ok(consentService.getMyConsents(authentication.getName()));
    }

    /**
     * GET /api/consent/doctors
     * Get all available doctors (for the patient consent grant UI dropdown).
     * Accessible by patients to see who they can grant consent to.
     */
    @GetMapping("/doctors")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<List<Map<String, Object>>> getAllDoctors() {
        return ResponseEntity.ok(doctorService.getAllDoctors());
    }
}
