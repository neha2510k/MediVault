package com.medivault.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * EmergencyQrToken — stores the time-limited secure token displayed as a QR code
 * on the patient's dashboard.
 *
 * QR CODE SECURITY MODEL:
 * ─────────────────────────────────────────────────────────────────
 * The QR code encodes ONLY this token string (a UUID) — NEVER any medical data.
 * UUID v4 has 122 bits of randomness, making brute-force guessing infeasible.
 *
 * Two scan modes:
 *   1. CRITICAL INFO: returns only blood group, allergies, and emergency contact
 *      (from GENERAL_CHECKUP records) instantly. No approval needed but logged.
 *   2. FULL ACCESS: returns the patient's ID so the scanning doctor/admin can
 *      pre-fill a break-glass request, which still requires dual-admin approval.
 *
 * Token lifecycle:
 *   - Created when patient visits /patient/qr
 *   - Expires after 24 hours (expiresAt)
 *   - Patient can regenerate at any time (old token is replaced)
 * ─────────────────────────────────────────────────────────────────
 */
@Entity
@Table(name = "emergency_qr_tokens",
    indexes = {
        @Index(name = "idx_qr_token", columnList = "token", unique = true),
        @Index(name = "idx_qr_patient", columnList = "patient_id")
    }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EmergencyQrToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The patient whose emergency access this QR code represents.
     * One patient → one active token at a time.
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "patient_id", nullable = false)
    private User patient;

    /**
     * The actual token string encoded into the QR image.
     * Format: UUID v4 (e.g., "550e8400-e29b-41d4-a716-446655440000")
     * Generated via java.util.UUID.randomUUID().toString()
     */
    @Column(nullable = false, unique = true, length = 64)
    private String token;

    /** When this token was generated */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /**
     * When this token expires — 24 hours after creation.
     * Server-side enforcement: any scan after this time returns 403.
     */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** True if this token is still valid (not yet replaced or expired by admin) */
    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.expiresAt == null) {
            this.expiresAt = this.createdAt.plusHours(24);
        }
    }

    /** Returns true if the token is within its validity window */
    public boolean isValid() {
        return active && LocalDateTime.now().isBefore(expiresAt);
    }
}
