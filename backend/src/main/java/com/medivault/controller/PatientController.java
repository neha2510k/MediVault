package com.medivault.controller;

import com.medivault.entity.MedicalRecord;
import com.medivault.service.PatientService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * PatientController — REST endpoints for patient record management.
 *
 * All endpoints here require ROLE_PATIENT (enforced in SecurityConfig).
 * The @PreAuthorize annotations add an extra layer of method-level security.
 *
 * Authentication object: Spring Security injects this automatically.
 * authentication.getName() returns the username from the JWT token.
 */
@RestController
@RequestMapping("/api/patient")
@RequiredArgsConstructor
public class PatientController {

    private final PatientService patientService;

    /**
     * POST /api/patient/records
     * Upload a new medical record with optional file attachment.
     *
     * This is a multipart request:
     *   - "title": form field (text)
     *   - "content": form field (text, optional)
     *   - "category": form field (enum name)
     *   - "file": optional file part (PDF, JPG, PNG)
     *
     * The record title and content are encrypted server-side before DB storage.
     */
    @PostMapping("/records")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Map<String, Object>> uploadRecord(
        Authentication authentication,
        @RequestParam("title") String title,
        @RequestParam(value = "content", required = false) String content,
        @RequestParam("category") String category,
        @RequestParam(value = "file", required = false) MultipartFile file
    ) throws Exception {

        MedicalRecord.RecordCategory recordCategory =
            MedicalRecord.RecordCategory.valueOf(category.toUpperCase());

        var record = patientService.uploadRecord(
            authentication.getName(),
            title, content, recordCategory, file
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
            "message", "Record uploaded and encrypted successfully",
            "recordId", record.getId(),
            "category", record.getCategory().name(),
            "uploadTimestamp", record.getUploadTimestamp().toString()
        ));
    }

    /**
     * GET /api/patient/records
     * Get all of the authenticated patient's own NON-DELETED records (decrypted).
     *
     * Soft-deleted records are excluded automatically by the repository query.
     */
    @GetMapping("/records")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<List<Map<String, Object>>> getMyRecords(Authentication authentication) {
        List<Map<String, Object>> records = patientService.getMyRecords(authentication.getName());
        return ResponseEntity.ok(records);
    }

    /**
     * PUT /api/patient/records/{id}
     * Edit an existing medical record owned by the authenticated patient.
     *
     * SECURITY:
     *   - Only the owning patient can edit their record (ownership checked in service)
     *   - Deleted records cannot be edited
     *   - Doctors/admins cannot reach this endpoint (ROLE_PATIENT required)
     *
     * The title and content are re-encrypted with a fresh IV on each edit,
     * so old ciphertext cannot be correlated with new ciphertext.
     *
     * Request body: { "title": "...", "content": "...", "category": "LAB_REPORT" }
     */
    @PutMapping("/records/{id}")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Map<String, Object>> updateRecord(
        Authentication authentication,
        @PathVariable Long id,
        @RequestBody Map<String, String> body
    ) {
        String title    = body.get("title");
        String content  = body.get("content");
        String category = body.get("category");

        if (title == null || title.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Title is required"));
        }
        if (category == null || category.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Category is required"));
        }

        MedicalRecord.RecordCategory recordCategory;
        try {
            recordCategory = MedicalRecord.RecordCategory.valueOf(category.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid category: " + category));
        }

        var updated = patientService.updateRecord(
            authentication.getName(), id, title, content, recordCategory);

        return ResponseEntity.ok(Map.of(
            "message", "Record updated and re-encrypted successfully",
            "recordId", updated.getId(),
            "category", updated.getCategory().name()
        ));
    }

    /**
     * DELETE /api/patient/records/{id}
     * Soft-delete a medical record owned by the authenticated patient.
     *
     * SECURITY:
     *   - Only the owning patient can delete their record (ownership checked in service)
     *   - Soft delete: the row remains in the DB; only the deleted flag is set to true
     *   - The audit log entry is preserved
     *   - Doctors/admins cannot reach this endpoint (ROLE_PATIENT required)
     *
     * Returns 204 No Content on success.
     */
    @DeleteMapping("/records/{id}")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<Void> deleteRecord(
        Authentication authentication,
        @PathVariable Long id
    ) {
        patientService.deleteRecord(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * GET /api/patient/categories
     * Get all available record categories (for the upload form dropdown).
     */
    @GetMapping("/categories")
    public ResponseEntity<MedicalRecord.RecordCategory[]> getCategories() {
        return ResponseEntity.ok(MedicalRecord.RecordCategory.values());
    }
}
