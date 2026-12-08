package com.medivault.controller;

import com.medivault.dto.BreakGlassRequestDto;
import com.medivault.service.AdminService;
import com.medivault.service.AuditLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * AdminController — Hospital Admin endpoints:
 *   - User management
 *   - Break-glass request and approval
 *   - Audit log viewing
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final AuditLogService auditLogService;

    /** GET /api/admin/users — List all registered users */
    @GetMapping("/users")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<List<Map<String, Object>>> getAllUsers() {
        return ResponseEntity.ok(adminService.getAllUsers());
    }

    /**
     * POST /api/admin/break-glass/request
     * Initiate a break-glass emergency access request.
     * Body: { patientId, reason }
     */
    @PostMapping("/break-glass/request")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, Object>> requestBreakGlass(
        Authentication authentication,
        @Valid @RequestBody BreakGlassRequestDto request
    ) {
        var bgRequest = adminService.requestBreakGlass(
            authentication.getName(),
            request.getPatientId(),
            request.getReason()
        );

        return ResponseEntity.ok(Map.of(
            "message", "Break-glass request submitted. Awaiting second admin approval.",
            "requestId", bgRequest.getId(),
            "status", bgRequest.getStatus().name()
        ));
    }

    /**
     * POST /api/admin/break-glass/{requestId}/approve
     * Second admin APPROVES the break-glass request.
     */
    @PostMapping("/break-glass/{requestId}/approve")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, String>> approveBreakGlass(
        Authentication authentication,
        @PathVariable Long requestId
    ) {
        adminService.approveOrDenyBreakGlass(authentication.getName(), requestId, true);
        return ResponseEntity.ok(Map.of("message", "Break-glass request APPROVED. Access window: 1 hour."));
    }

    /**
     * POST /api/admin/break-glass/{requestId}/deny
     * Second admin DENIES the break-glass request.
     */
    @PostMapping("/break-glass/{requestId}/deny")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<Map<String, String>> denyBreakGlass(
        Authentication authentication,
        @PathVariable Long requestId
    ) {
        adminService.approveOrDenyBreakGlass(authentication.getName(), requestId, false);
        return ResponseEntity.ok(Map.of("message", "Break-glass request DENIED."));
    }

    /**
     * GET /api/admin/break-glass/{requestId}/access
     * Requesting admin accesses patient records via approved break-glass.
     */
    @GetMapping("/break-glass/{requestId}/access")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<List<Map<String, Object>>> breakGlassAccess(
        Authentication authentication,
        @PathVariable Long requestId
    ) {
        return ResponseEntity.ok(adminService.breakGlassAccess(authentication.getName(), requestId));
    }

    /** GET /api/admin/break-glass/pending — All pending requests awaiting approval */
    @GetMapping("/break-glass/pending")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<List<Map<String, Object>>> getPendingRequests() {
        return ResponseEntity.ok(adminService.getPendingBreakGlassRequests());
    }

    /** GET /api/admin/break-glass/all — Full history of all break-glass requests */
    @GetMapping("/break-glass/all")
    @PreAuthorize("hasRole('HOSPITAL_ADMIN')")
    public ResponseEntity<List<Map<String, Object>>> getAllRequests() {
        return ResponseEntity.ok(adminService.getAllBreakGlassRequests());
    }
}
