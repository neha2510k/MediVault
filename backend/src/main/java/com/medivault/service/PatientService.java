package com.medivault.service;

import com.medivault.config.AesEncryptionUtil;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import com.medivault.repository.MedicalRecordRepository;
import com.medivault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * PatientService — handles all patient-facing operations:
 *   - Uploading medical records (with AES-256-GCM encryption)
 *   - Retrieving their own records (with decryption)
 *   - Editing their own records (re-encrypts with correct IV)
 *   - Soft-deleting their own records (sets deleted=true, preserves audit)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PatientService {

    private final MedicalRecordRepository medicalRecordRepository;
    private final UserRepository userRepository;
    private final AesEncryptionUtil aesEncryptionUtil;
    private final AuditLogService auditLogService;

    @Value("${file.upload.dir}")
    private String uploadDir;

    /**
     * Upload a new medical record for a patient.
     *
     * ENCRYPTION FLOW:
     *   1. Encrypt the title using AES-256-GCM → get (ciphertext, IV)
     *   2. Encrypt the content using the SAME IV as the title.
     *      IMPORTANT: both fields share one IV (stored in encryptionIv).
     *      Using encrypt(content, iv) guarantees the stored IV decrypts both.
     *   3. If a file is attached, save it to the filesystem with a UUID name
     *   4. Store encrypted fields + IV + file path in MySQL
     */
    @Transactional
    public MedicalRecord uploadRecord(
        String patientUsername,
        String title,
        String content,
        MedicalRecord.RecordCategory category,
        MultipartFile file
    ) throws IOException {

        // Load the patient from DB
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientUsername));

        // Encrypt the record title — generates a fresh random IV for this record
        AesEncryptionUtil.EncryptionResult titleEncrypted = aesEncryptionUtil.encrypt(title);

        // Encrypt the content using the SAME IV as the title.
        // Only one IV (encryptionIv) is stored per record. Both title and content
        // MUST be encrypted with that same IV so they can be decrypted later.
        AesEncryptionUtil.EncryptionResult contentEncrypted = content != null && !content.isBlank()
            ? aesEncryptionUtil.encrypt(content, titleEncrypted.ivBase64())
            : new AesEncryptionUtil.EncryptionResult("", titleEncrypted.ivBase64());

        // Handle optional file upload
        String filePath = null;
        String originalFilename = null;
        if (file != null && !file.isEmpty()) {
            filePath = saveFile(file);
            originalFilename = file.getOriginalFilename();
        }

        // Build and save the medical record entity
        MedicalRecord record = MedicalRecord.builder()
            .patient(patient)
            .titleEncrypted(titleEncrypted.ciphertextBase64())
            .contentEncrypted(contentEncrypted.ciphertextBase64())
            .encryptionIv(titleEncrypted.ivBase64())  // One IV stored; used for both fields
            .category(category)
            .filePath(filePath)
            .originalFilename(originalFilename)
            .build();

        MedicalRecord saved = medicalRecordRepository.save(record);
        log.info("Patient '{}' uploaded record id={} category={}", patientUsername, saved.getId(), category);

        // Log the upload event in the audit trail
        auditLogService.log(patient, "RECORD_UPLOADED", saved, null, "SUCCESS",
            "Uploaded record: category=" + category, false);

        return saved;
    }

    /**
     * Get all NON-DELETED records for the authenticated patient, decrypted.
     *
     * DECRYPTION FLOW:
     *   1. Fetch all non-deleted MedicalRecord rows for this patient from MySQL
     *   2. For each record: decrypt title and content using stored IV
     *   3. Return as a list of maps with decrypted values
     *
     * @param patientUsername The authenticated patient's username
     * @return List of decrypted record maps for the UI
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMyRecords(String patientUsername) {
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientUsername));

        List<MedicalRecord> records =
            medicalRecordRepository.findByPatientAndDeletedFalseOrderByUploadTimestampDesc(patient);

        return records.stream()
            .map(r -> decryptRecord(r))
            .collect(Collectors.toList());
    }

    /**
     * Edit an existing medical record owned by the authenticated patient.
     *
     * SECURITY: verifies ownership via findByIdAndPatientAndDeletedFalse —
     * if the record doesn't exist, is deleted, or belongs to a different patient,
     * throws AccessDeniedException → 403.
     *
     * ENCRYPTION: re-encrypts title and content with a new random IV so old
     * ciphertext cannot be correlated with new ciphertext. The new IV replaces
     * the old one in encryptionIv.
     *
     * @param patientUsername The authenticated patient's username
     * @param recordId        ID of the record to edit
     * @param newTitle        New title (will be re-encrypted)
     * @param newContent      New content (will be re-encrypted with same new IV)
     * @param newCategory     New category
     * @return Updated MedicalRecord entity (with newly encrypted fields)
     */
    @Transactional
    public MedicalRecord updateRecord(
        String patientUsername,
        Long recordId,
        String newTitle,
        String newContent,
        MedicalRecord.RecordCategory newCategory
    ) {
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientUsername));

        // Ownership + existence + not-deleted check in one query
        MedicalRecord record = medicalRecordRepository
            .findByIdAndPatientAndDeletedFalse(recordId, patient)
            .orElseThrow(() -> new AccessDeniedException(
                "Record not found or you do not have permission to edit it"));

        // Re-encrypt title with a fresh IV
        AesEncryptionUtil.EncryptionResult titleEncrypted = aesEncryptionUtil.encrypt(newTitle);

        // Re-encrypt content with the SAME new IV as title (critical — same IV must be stored)
        AesEncryptionUtil.EncryptionResult contentEncrypted = newContent != null && !newContent.isBlank()
            ? aesEncryptionUtil.encrypt(newContent, titleEncrypted.ivBase64())
            : new AesEncryptionUtil.EncryptionResult("", titleEncrypted.ivBase64());

        // Update the record fields
        record.setTitleEncrypted(titleEncrypted.ciphertextBase64());
        record.setContentEncrypted(contentEncrypted.ciphertextBase64());
        record.setEncryptionIv(titleEncrypted.ivBase64());  // Replace with new IV
        record.setCategory(newCategory);

        MedicalRecord updated = medicalRecordRepository.save(record);
        log.info("Patient '{}' updated record id={}", patientUsername, recordId);

        // Audit: log the edit without exposing any plaintext
        auditLogService.log(patient, "RECORD_UPDATED", updated, null, "SUCCESS",
            String.format("Patient edited record id=%d (category=%s)", recordId, newCategory), false);

        return updated;
    }

    /**
     * Soft-delete a medical record owned by the authenticated patient.
     *
     * SECURITY: same ownership check as updateRecord — a patient can only
     * delete their own non-deleted records.
     *
     * SOFT DELETE: sets deleted=true. The row stays in MySQL so the audit
     * chain is never broken. The record is invisible to all normal APIs.
     *
     * @param patientUsername The authenticated patient's username
     * @param recordId        ID of the record to delete
     */
    @Transactional
    public void deleteRecord(String patientUsername, Long recordId) {
        User patient = userRepository.findByUsername(patientUsername)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientUsername));

        // Ownership + existence + not-deleted check
        MedicalRecord record = medicalRecordRepository
            .findByIdAndPatientAndDeletedFalse(recordId, patient)
            .orElseThrow(() -> new AccessDeniedException(
                "Record not found or you do not have permission to delete it"));

        // Soft delete — mark as deleted, preserve the row
        record.setDeleted(true);
        medicalRecordRepository.save(record);

        log.info("Patient '{}' soft-deleted record id={}", patientUsername, recordId);

        // Audit: log the deletion
        auditLogService.log(patient, "RECORD_DELETED", record, null, "SUCCESS",
            String.format("Patient soft-deleted record id=%d (category=%s)",
                recordId, record.getCategory()), false);
    }

    /**
     * Decrypt a single MedicalRecord and return as a Map for JSON response.
     * The Map avoids returning raw entity fields (e.g., patient object) to the client.
     *
     * Content decryption is wrapped in a try/catch: records uploaded before the
     * IV-consistency fix had their content encrypted with a now-lost random IV.
     * Failing gracefully (returning empty content) prevents those old records from
     * crashing the entire GET request.
     */
    public Map<String, Object> decryptRecord(MedicalRecord record) {
        String title = aesEncryptionUtil.decrypt(
            record.getTitleEncrypted(), record.getEncryptionIv());

        String content = "";
        if (record.getContentEncrypted() != null && !record.getContentEncrypted().isEmpty()) {
            try {
                content = aesEncryptionUtil.decrypt(
                    record.getContentEncrypted(), record.getEncryptionIv());
            } catch (Exception e) {
                log.warn("Content decryption failed for record id={} (likely pre-fix IV mismatch): {}",
                    record.getId(), e.getMessage());
                content = "";
            }
        }

        return Map.of(
            "id", record.getId(),
            "title", title,
            "content", content,
            "category", record.getCategory().name(),
            "uploadTimestamp", record.getUploadTimestamp().toString(),
            "originalFilename", record.getOriginalFilename() != null ? record.getOriginalFilename() : "",
            "hasFile", record.getFilePath() != null
        );
    }

    /**
     * Save an uploaded file to the filesystem.
     * Uses UUID as the filename to prevent path traversal attacks and collisions.
     */
    private String saveFile(MultipartFile file) throws IOException {
        Path uploadPath = Paths.get(uploadDir);
        if (!Files.exists(uploadPath)) {
            Files.createDirectories(uploadPath);
        }

        String originalName = file.getOriginalFilename();
        String extension = (originalName != null && originalName.contains("."))
            ? originalName.substring(originalName.lastIndexOf("."))
            : "";
        String uuidFilename = UUID.randomUUID().toString() + extension;

        Path filePath = uploadPath.resolve(uuidFilename);
        Files.copy(file.getInputStream(), filePath, StandardCopyOption.REPLACE_EXISTING);

        log.info("Saved file: {} → {}", originalName, filePath.toAbsolutePath());
        return filePath.toAbsolutePath().toString();
    }
}
