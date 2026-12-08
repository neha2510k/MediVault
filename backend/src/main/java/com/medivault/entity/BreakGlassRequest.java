package com.medivault.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * BreakGlassRequest entity — models the dual-admin approval flow for
 * emergency access to patient records without normal consent.
 *
 * BREAK-GLASS PROTOCOL:
 * ─────────────────────────────────────────────────────────────────
 * Named after the physical "break the glass" emergency procedure.
 * In medical settings, emergencies may require immediate record access
 * even when the patient hasn't granted consent (e.g., unconscious patient).
 *
 * DUAL APPROVAL REQUIREMENT:
 *   - Admin A submits a BreakGlassRequest (status = PENDING)
 *   - Admin B (different from A) reviews and APPROVES or DENIES
 *   - Admin A CANNOT approve their own request (enforced in AdminService)
 *   - This "two-person rule" prevents a single admin from abusing access
 *
 * AUDIT TRAIL:
 *   - Every break-glass event generates a distinctly flagged audit entry
 *     (isBreakGlass = true) so it stands out in the audit log
 *   - The requesting admin, approving admin, patient, and reason are all logged
 *
 * ACCESS WINDOW:
 *   - Upon approval, the requesting admin gets a short access window (1 hour)
 *   - After the window expires, no further break-glass access without a new request
 * ─────────────────────────────────────────────────────────────────
 */
@Entity
@Table(name = "break_glass_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BreakGlassRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The admin who initiated the emergency access request */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "requesting_admin_id", nullable = false)
    private User requestingAdmin;

    /**
     * The admin who approved or denied the request.
     * NULL while status is PENDING — set when a second admin acts on this request.
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "approving_admin_id")
    private User approvingAdmin;

    /** The patient whose records are being requested for emergency access */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "patient_id", nullable = false)
    private User patient;

    /** Clinical justification for the emergency access (mandatory) */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    /**
     * Current status of the request:
     *   PENDING  - Submitted, awaiting second admin's decision
     *   APPROVED - Second admin approved; requesting admin has access window
     *   DENIED   - Second admin denied the request
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private BreakGlassStatus status = BreakGlassStatus.PENDING;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    /** Set when approving admin acts on the request */
    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    /**
     * End of the access window (requestedAt + 1 hour upon approval).
     * After this time, break-glass access is no longer valid.
     */
    @Column(name = "access_expires_at")
    private LocalDateTime accessExpiresAt;

    @PrePersist
    public void prePersist() {
        this.requestedAt = LocalDateTime.now();
    }

    public enum BreakGlassStatus {
        PENDING,
        APPROVED,
        DENIED
    }
}
