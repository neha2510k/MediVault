package com.medivault.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * AuditLog entity — tamper-evident, SHA-256 hash-chained audit trail.
 * See original for full documentation of the hash chain algorithm.
 */
@Entity
@Table(name = "audit_logs",
    indexes = {
        @Index(name = "idx_audit_actor", columnList = "actor_id"),
        @Index(name = "idx_audit_timestamp", columnList = "timestamp")
    }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDateTime timestamp;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "actor_id", nullable = false)
    private User actor;

    /**
     * Type of action performed (RECORD_ACCESS_GRANTED, RECORD_ACCESS_DENIED,
     * CONSENT_GRANTED, BREAK_GLASS_ACCESS, etc.)
     */
    @Column(name = "action_type", nullable = false, length = 50)
    private String actionType;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "target_record_id")
    private MedicalRecord targetRecord;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "target_user_id")
    private User targetUser;

    /** "SUCCESS" or "DENIED" */
    @Column(nullable = false, length = 20)
    private String outcome;

    @Column(columnDefinition = "TEXT")
    private String details;

    /**
     * Hash of the PREVIOUS audit log entry.
     * First entry uses "GENESIS" as previous_hash.
     * HASH CHAIN: previousHash links this entry to the one before it.
     * Changing any entry in the chain breaks all subsequent previousHash links.
     */
    @Column(name = "previous_hash", nullable = false, length = 64)
    private String previousHash;

    /**
     * SHA-256 hash of THIS entry's data combined with previous_hash.
     * Formula: SHA256(id||timestamp||actorId||actionType||outcome||previousHash)
     * Stored as 64-character hex string.
     */
    @Column(name = "entry_hash", nullable = false, length = 64)
    private String entryHash;

    /**
     * True for BREAK_GLASS_ACCESS / BREAK_GLASS_APPROVED entries.
     * Named "breakGlass" (not "isBreakGlass") for Lombok @Getter compatibility:
     * Lombok generates isXxx() for boolean fields named with 'is' prefix,
     * which can cause ambiguity. Using 'breakGlass' generates isBreakGlass() cleanly.
     */
    @Column(name = "is_break_glass", nullable = false)
    private boolean breakGlass;

    @PrePersist
    public void prePersist() {
        if (this.timestamp == null) {
            this.timestamp = LocalDateTime.now();
        }
    }
}
