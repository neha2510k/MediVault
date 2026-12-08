package com.medivault.controller;

import com.medivault.entity.MedicalRecord;
import com.medivault.service.AiIntegrationService;
import com.medivault.service.ConsentService;
import com.medivault.service.DoctorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * DoctorController — endpoints for doctors to view consented patient records.
 *
 * All access is consent-gated. Attempting to access records without
 * active consent returns 403 Forbidden and is logged in the audit trail.
 */
@Slf4j
@RestController
@RequestMapping("/api/doctor")
@RequiredArgsConstructor
public class DoctorController {

    private final DoctorService doctorService;
    private final ConsentService consentService;
    private final AiIntegrationService aiIntegrationService;

    /**
     * GET /api/doctor/records/{patientId}/{category}
     */
    @GetMapping("/records/{patientId}/{category}")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<List<Map<String, Object>>> getConsentedRecords(
        Authentication authentication,
        @PathVariable Long patientId,
        @PathVariable String category
    ) {
        MedicalRecord.RecordCategory recordCategory =
            MedicalRecord.RecordCategory.valueOf(category.toUpperCase());

        List<Map<String, Object>> records = doctorService.getConsentedRecords(
            authentication.getName(),
            patientId,
            recordCategory
        );

        return ResponseEntity.ok(records);
    }

    /**
     * GET /api/doctor/file/{recordId}
     * Doctor downloads/views the file attached to a specific medical record.
     *
     * Consent is re-checked inside DoctorService.serveRecordFile().
     * The filesystem path is never exposed — only the raw bytes are returned.
     * Content-Disposition: inline causes the browser to display (not download) PDFs.
     */
    @GetMapping("/file/{recordId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<Resource> downloadRecordFile(
        Authentication authentication,
        @PathVariable Long recordId
    ) throws Exception {
        DoctorService.FileResult result = doctorService.serveRecordFile(
            authentication.getName(), recordId
        );

        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(result.mimeType()))
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "inline; filename=\"" + result.filename() + "\"")
            .body(result.resource());
    }

    /**
     * POST /api/doctor/summarize-pdf/{recordId}
     * Doctor requests an AI-generated summary of a PDF attached to a specific record.
     *
     * Flow:
     *   1. Consent-gated file path retrieval via DoctorService.getRecordFilePath()
     *   2. Python /extract-pdf-text extracts selectable text from the PDF
     *   3. Python /summarize generates a Gemini summary from the extracted text
     *
     * Returns: { summary, aiPowered, pdfPageCount, extractionMethod, message }
     */
    @PostMapping("/summarize-pdf/{recordId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<Map<String, Object>> summarizePdf(
        Authentication authentication,
        @PathVariable Long recordId
    ) {
        try {
            // Returns {filePath, title} after consent check
            Map<String, Object> fileInfo = doctorService.getRecordFileInfo(
                authentication.getName(), recordId);

            String filePath   = (String) fileInfo.get("filePath");
            String title      = (String) fileInfo.get("title");

            Map<String, Object> result = aiIntegrationService.summarizePdf(
                filePath, recordId, title);

            log.info("PDF summary requested for record id={} by doctor '{}'",
                recordId, authentication.getName());

            return ResponseEntity.ok(result);
        } catch (org.springframework.security.access.AccessDeniedException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("PDF summarization failed for record id={}: {}", recordId, e.getMessage());
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * GET /api/doctor/consents
     */
    @GetMapping("/consents")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<List<Map<String, Object>>> getMyConsents(Authentication authentication) {
        return ResponseEntity.ok(consentService.getDoctorConsents(authentication.getName()));
    }
}
