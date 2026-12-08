package com.medivault.controller;

import com.medivault.service.AiIntegrationService;
import com.medivault.service.AuditLogService;
import com.medivault.service.DoctorService;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.AuditLog;
import com.medivault.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AiController — endpoints that proxy AI features to the Python ai-service.
 *
 * ENDPOINTS:
 *   POST /api/ai/summarize/{patientId}
 *     → Doctor requests a Gemini-powered summary of a consented patient's records.
 *       Requires an active consent for the requested category (or uses ALL_RECORDS).
 *       Returns: { summary, recordCount, aiPowered }
 *
 *   GET /api/ai/anomalies
 *     → Admin triggers Isolation Forest anomaly detection on recent audit events.
 *       Returns: { anomaliesDetected, flags, riskScore, modelInfo }
 *
 *   GET /api/ai/anomalies/model-info
 *     → Returns the ML model's precision, recall, F1 for display in the UI.
 */
@Slf4j
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiIntegrationService aiIntegrationService;
    private final AuditLogService auditLogService;
    private final AuditLogRepository auditLogRepository;
    private final DoctorService doctorService;

    /**
     * POST /api/ai/summarize/{patientId}?category=LAB_REPORT
     * Doctor requests an AI-generated summary of a patient's records.
     *
     * Requires the doctor to have active consent for the given category.
     * The doctor's normal consented-record access flow is reused — no new
     * permission model needed.
     */
    @PostMapping("/summarize/{patientId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, Object>> summarizePatientRecords(
        Authentication authentication,
        @PathVariable Long patientId,
        @RequestParam(defaultValue = "LAB_REPORT") String category
    ) {
        // Reuse DoctorService.getConsentedRecords() — it enforces consent and logs access
        MedicalRecord.RecordCategory recordCategory;
        try {
            recordCategory = MedicalRecord.RecordCategory.valueOf(category.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of(
                "error", "Invalid category: " + category
            ));
        }

        List<Map<String, Object>> records;
        try {
            records = doctorService.getConsentedRecords(
                authentication.getName(), patientId, recordCategory
            );
        } catch (RuntimeException e) {
            // Consent check failed or patient not found
            return ResponseEntity.status(403).body(Map.of(
                "error", e.getMessage(),
                "tip", "Ensure the patient has granted consent for this record category."
            ));
        }

        // Call Python AI service (Gemini)
        Map<String, Object> aiResult = aiIntegrationService.summarizeRecords(records);

        log.info("AI summary generated for patient {} by {} | aiPowered={} | records={}",
            patientId, authentication.getName(),
            aiResult.get("aiPowered"), records.size());

        return ResponseEntity.ok(aiResult);
    }

    /**
     * GET /api/ai/anomalies?limit=200
     * Admin triggers anomaly detection on the most recent audit events.
     *
     * Loads the last `limit` audit log entries, forwards them to the Python
     * Isolation Forest service, and returns the detection result with flags
     * and the ML model's precision/recall metrics.
     */
    @GetMapping("/anomalies")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, Object>> detectAnomalies(
        @RequestParam(defaultValue = "200") int limit
    ) {
        // Load recent audit events from DB
        Page<AuditLog> recentPage = auditLogRepository.findAllByOrderByTimestampDesc(
            PageRequest.of(0, Math.min(limit, 500))
        );

        List<Map<String, Object>> auditEvents = recentPage.getContent().stream()
            .map(a -> {
                Map<String, Object> ev = new HashMap<>();
                ev.put("id", a.getId());
                ev.put("timestamp", a.getTimestamp().toString());
                ev.put("actorUsername", a.getActor().getUsername());
                ev.put("actorRole", a.getActor().getRole().name());
                ev.put("actionType", a.getActionType());
                ev.put("outcome", a.getOutcome());
                ev.put("isBreakGlass", a.isBreakGlass());
                ev.put("targetUser", a.getTargetUser() != null
                    ? a.getTargetUser().getFullName() : null);
                return ev;
            })
            .collect(Collectors.toList());

        // Call Python Isolation Forest service
        Map<String, Object> result = aiIntegrationService.detectAnomalies(auditEvents);

        log.info("Anomaly detection run: eventsAnalyzed={} anomaliesFound={}",
            auditEvents.size(),
            result.getOrDefault("anomalies_detected", false));

        return ResponseEntity.ok(result);
    }

    /**
     * GET /api/ai/anomalies/model-info
     * Return the trained Isolation Forest model's precision/recall/F1 and config.
     * Used by the admin UI's "Model Performance" panel.
     */
    @GetMapping("/anomalies/model-info")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, Object>> modelInfo() {
        Map<String, Object> info = aiIntegrationService.getAnomalyModelInfo();
        return ResponseEntity.ok(info);
    }
}
