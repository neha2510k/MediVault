package com.medivault.controller;

import com.medivault.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.medivault.entity.AuditLog;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AuditController — endpoints for viewing and verifying the audit log.
 * Only HOSPITAL_ADMIN can access these endpoints.
 *
 * NOTE: We use HashMap instead of Map.of() here because Map.of()
 * only supports up to 10 key-value pairs, and our audit entries have 12 fields.
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogService auditLogService;

    /**
     * GET /api/audit/logs?page=0&size=20
     * Get paginated audit log entries (newest first).
     */
    @GetMapping("/logs")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, Object>> getAuditLog(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        Page<AuditLog> auditPage = auditLogService.getAuditLog(page, size);

        List<Map<String, Object>> entries = auditPage.getContent().stream()
            .map(a -> {
                // Use HashMap (not Map.of()) — audit entries have 12+ fields,
                // exceeding Map.of()'s 10-pair limit
                Map<String, Object> entry = new HashMap<>();
                entry.put("id", a.getId());
                entry.put("timestamp", a.getTimestamp().toString());
                entry.put("actorUsername", a.getActor().getUsername());
                entry.put("actorRole", a.getActor().getRole().name());
                entry.put("actionType", a.getActionType());
                entry.put("outcome", a.getOutcome());
                entry.put("details", a.getDetails() != null ? a.getDetails() : "");
                entry.put("entryHash", a.getEntryHash().substring(0, 12) + "...");
                entry.put("previousHash", a.getPreviousHash().length() > 12
                    ? a.getPreviousHash().substring(0, 12) + "..." : a.getPreviousHash());
                entry.put("isBreakGlass", a.isBreakGlass());
                entry.put("targetUser", a.getTargetUser() != null
                    ? a.getTargetUser().getFullName() : "");
                entry.put("targetRecord", a.getTargetRecord() != null
                    ? a.getTargetRecord().getId().toString() : "");
                return entry;
            })
            .collect(Collectors.toList());

        return ResponseEntity.ok(Map.of(
            "entries", entries,
            "totalEntries", auditPage.getTotalElements(),
            "totalPages", auditPage.getTotalPages(),
            "currentPage", auditPage.getNumber()
        ));
    }

    /**
     * GET /api/audit/verify
     * Verify the integrity of the entire hash chain.
     * Recomputes all hashes and checks for tampering.
     *
     * Returns: { valid: true/false, message: "...", tamperedEntryId: ... }
     */
    @GetMapping("/verify")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, Object>> verifyChain() {
        AuditLogService.VerificationResult result = auditLogService.verifyChainIntegrity();
        // Return as a plain Map to avoid nested-record serialization issues
        Map<String, Object> response = new HashMap<>();
        response.put("valid", result.valid());
        response.put("message", result.message());
        response.put("tamperedEntryId", result.tamperedEntryId());
        return ResponseEntity.ok(response);
    }
}
