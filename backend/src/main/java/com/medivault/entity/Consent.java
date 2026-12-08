package com.medivault.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Consent entity — represents a patient's explicit, time-limited authorization
 * for a specific doctor to view a specific category of their medical records.
 *
 * CONSENT MODEL:
 * ─────────────────────────────────────────────────────────────────
 * This implements "fine-grained, time-limited consent", meaning:
 *
 * 1. FINE-GRAINED: Consent is per record category (e.g., LAB_REPORT only).
 *    A doctor cannot see PRESCRIPTION records if consent was only granted
 *    for LAB_REPORT — even if other consents exist.
 *
 * 2. TIME-LIMITED: Each consent has a validFrom and validUntil timestamp.
 *    After validUntil passes, the doctor's access is automatically blocked.
 *    No manual revocation needed for expiry — just check the timestamp.
 *
 * 3. REVOCABLE: The patient can revoke at any time by setting revokedAt.
 *    A consent is "active" if: isActive=true AND revokedAt IS NULL
 *                              AND validFrom <= NOW() <= validUntil
 *
 * PRIVACY BENEFIT:
 * Traditional systems give doctors full record access. MediVault gives
 * patients surgical precision — "Show Dr. Smith only my lab reports
 * for the next 7 days."
 * ─────────────────────────────────────────────────────────────────
 */
@Entity
@Table(name = "consents",
    indexes = {
        @Index(name = "idx_consent_patient", columnList = "patient_id"),
        @Index(name = "idx_consent_doctor", columnList = "doctor_id")
    }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Consent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The patient granting access */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "patient_id", nullable = false)
    private User patient;

    /** The doctor receiving access */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "doctor_id", nullable = false)
    private User doctor;

    /**
     * Which category of records this consent applies to.
     * Consent is per-category — a separate Consent row is needed per category.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "record_category", nullable = false, length = 30)
    private MedicalRecord.RecordCategory recordCategory;

    /** Consent is effective from this timestamp */
    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    /** Consent expires at this timestamp (auto-expiry without revocation) */
    @Column(name = "valid_until", nullable = false)
    private LocalDateTime validUntil;

    /**
     * Set when patient explicitly revokes consent before expiry.
     * If null: consent has not been manually revoked (may still expire naturally).
     */
    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    /**
     * Soft-delete flag: false when revoked or expired.
     * Used for quick active-consent lookups.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "granted_at", nullable = false)
    private LocalDateTime grantedAt;

    @PrePersist
    public void prePersist() {
        this.grantedAt = LocalDateTime.now();
    }
}
