package com.medivault.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * MedicalRecord entity — stores encrypted medical data for a patient.
 *
 * ENCRYPTION STRATEGY:
 * ─────────────────────────────────────────────────────────────────
 * Fields 'titleEncrypted' and 'contentEncrypted' contain AES-256-GCM
 * ciphertext, Base64-encoded for safe storage in a VARCHAR column.
 *
 * Each record has its own randomly generated IV (Initialization Vector),
 * stored in 'encryptionIv'. This ensures that even identical plaintext
 * produces different ciphertext for different records — critical for
 * defeating pattern-based attacks.
 *
 * File uploads (PDFs, images) are stored on the filesystem; only the
 * file path is stored in the DB. The filename on disk is a UUID to prevent
 * path traversal attacks.
 *
 * WHY AES-256-GCM?
 * - AES-256: 256-bit key, brute-force infeasible
 * - GCM mode: provides authenticated encryption (both confidentiality
 *   AND integrity — if ciphertext is tampered, decryption fails)
 * ─────────────────────────────────────────────────────────────────
 */
@Entity
@Table(name = "medical_records")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MedicalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The patient who owns this record.
     * ManyToOne: many records can belong to one patient.
     * FetchType.LAZY: don't load the full User object unless needed.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private User patient;

    /**
     * Record title — stored AES-256-GCM encrypted, then Base64-encoded.
     * Example plaintext: "Blood Test Results - March 2025"
     * Stored as: Base64(AES_GCM_Encrypt(plaintext, masterKey, iv))
     */
    @Column(name = "title_encrypted", nullable = false, columnDefinition = "TEXT")
    private String titleEncrypted;

    /**
     * Record content — the actual medical notes/data, encrypted.
     * Could be a doctor's note, lab values, diagnosis, etc.
     */
    @Column(name = "content_encrypted", columnDefinition = "LONGTEXT")
    private String contentEncrypted;

    /**
     * Base64-encoded AES IV (12 bytes for GCM mode).
     * Each record MUST have its own unique IV — reusing IVs with the same
     * key is a catastrophic security failure in GCM mode.
     */
    @Column(name = "encryption_iv", nullable = false, length = 32)
    private String encryptionIv;

    /**
     * Category of this medical record — used for fine-grained consent.
     * A doctor can be granted access to only specific categories.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RecordCategory category;

    /**
     * Filesystem path to the uploaded file (PDF, image).
     * Null if this is a text-only record.
     * Path uses UUID filename to prevent enumeration attacks.
     */
    @Column(name = "file_path", length = 500)
    private String filePath;

    /** Original filename provided by the uploader (for display purposes only) */
    @Column(name = "original_filename", length = 255)
    private String originalFilename;

    @Column(name = "upload_timestamp", nullable = false)
    private LocalDateTime uploadTimestamp;

    /**
     * Soft-delete flag. When true, the record is logically deleted:
     *   - Hidden from GET /api/patient/records
     *   - Hidden from doctor consent-based access
     *   - Preserved in the DB so the audit trail remains intact
     *
     * We NEVER physically delete medical records to maintain the
     * tamper-evident audit history chain.
     */
    @Column(name = "deleted", nullable = false)
    private boolean deleted = false;

    @PrePersist
    public void prePersist() {
        this.uploadTimestamp = LocalDateTime.now();
        this.deleted = false;
    }

    /**
     * Medical record categories — used for fine-grained consent control.
     * A patient can grant access to a doctor for only specific categories.
     */
    public enum RecordCategory {
        LAB_REPORT,        // Blood tests, urine tests, biopsy results
        PRESCRIPTION,      // Medications prescribed by doctors
        RADIOLOGY,         // X-rays, MRI scans, CT scans
        SURGICAL_NOTES,    // Operation reports and surgical records
        VACCINATION,       // Immunization history
        GENERAL_CHECKUP,   // Routine physical exam notes
        MENTAL_HEALTH,     // Psychiatry/psychology notes (especially sensitive)
        DENTAL             // Dental records
    }
}
