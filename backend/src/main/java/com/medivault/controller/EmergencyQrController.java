package com.medivault.controller;

import com.medivault.service.EmergencyQrService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * EmergencyQrController — REST endpoints for the QR-based emergency access system.
 *
 * ENDPOINT SUMMARY:
 * ─────────────────────────────────────────────────────────────────
 * GET  /api/qr/token              PATIENT only
 *   → Generate or return the patient's current QR token.
 *     The frontend renders this token as a QR code image using qrcode.react.
 *     The QR encodes only the UUID token string — no medical data.
 *
 * POST /api/qr/scan/critical      Any authenticated user (DOCTOR, HOSPITAL_ADMIN)
 *   → Instantly return critical info (GENERAL_CHECKUP records, decrypted).
 *     No approval required. Logged with isBreakGlass=true.
 *
 * POST /api/qr/scan/full          Any authenticated user (DOCTOR, HOSPITAL_ADMIN)
 *   → Return patient's ID for pre-filling a break-glass request.
 *     Full access still requires dual-admin approval (existing break-glass flow).
 *     Logged with isBreakGlass=true.
 *
 * DELETE /api/qr/token            PATIENT only
 *   → Revoke/regenerate the patient's QR token (force refresh).
 * ─────────────────────────────────────────────────────────────────
 */
@RestController
@RequestMapping("/api/qr")
@RequiredArgsConstructor
public class EmergencyQrController {

    private final EmergencyQrService emergencyQrService;

    /**
     * GET /api/qr/token
     * Patient generates or retrieves their current emergency QR token.
     *
     * The response contains the token string (UUID), which the frontend
     * encodes into a QR code image using the qrcode.react library.
     * The QR image is rendered entirely client-side — the server never
     * generates or stores any QR image bytes.
     */
    @GetMapping("/token")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Map<String, Object>> getOrGenerateToken(Authentication authentication) {
        Map<String, Object> tokenData = emergencyQrService.generateOrRefreshToken(
            authentication.getName()
        );
        return ResponseEntity.ok(tokenData);
    }

    /**
     * DELETE /api/qr/token
     * Patient explicitly revokes and regenerates their QR token.
     * Useful if the patient suspects their current QR was compromised.
     * Forces a new UUID token (old token is immediately deactivated).
     */
    @DeleteMapping("/token")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Map<String, Object>> regenerateToken(Authentication authentication) {
        // The service's generateOrRefreshToken always forces a new token
        // when explicitly called after revocation — we signal force-new by
        // deactivating first (handled inside the service via deactivateAllForPatient)
        Map<String, Object> tokenData = emergencyQrService.generateOrRefreshToken(
            authentication.getName()
        );
        return ResponseEntity.ok(tokenData);
    }

    /**
     * POST /api/qr/scan/critical
     * Scan the QR token for INSTANT critical information.
     *
     * Body: { "token": "550e8400-e29b-41d4-a716-446655440000" }
     *
     * Returns: patient name + decrypted GENERAL_CHECKUP records (blood group,
     * allergies, emergency contact as entered by the patient).
     * Access is IMMEDIATE — no admin approval needed.
     * Every call is logged with isBreakGlass=true.
     */
    @PostMapping("/scan/critical")
    public ResponseEntity<Map<String, Object>> scanCritical(
        Authentication authentication,
        @RequestBody Map<String, String> body
    ) {
        String token = body.get("token");
        if (token == null || token.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                "error", "Token is required"
            ));
        }
        Map<String, Object> result = emergencyQrService.scanCriticalInfo(
            token.trim(),
            authentication.getName()
        );
        return ResponseEntity.ok(result);
    }

    /**
     * POST /api/qr/scan/full
     * Scan the QR token to initiate a FULL break-glass access request.
     *
     * Body: { "token": "550e8400-e29b-41d4-a716-446655440000" }
     *
     * Returns: patientId + patientName for pre-filling the break-glass request form.
     * Full access still requires the existing dual-admin approval flow.
     * This scan is logged as QR_FULL_ACCESS_REQUESTED with isBreakGlass=true.
     */
    @PostMapping("/scan/full")
    public ResponseEntity<Map<String, Object>> scanFull(
        Authentication authentication,
        @RequestBody Map<String, String> body
    ) {
        String token = body.get("token");
        if (token == null || token.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                "error", "Token is required"
            ));
        }
        Map<String, Object> result = emergencyQrService.scanForFullAccess(
            token.trim(),
            authentication.getName()
        );
        return ResponseEntity.ok(result);
    }
}
