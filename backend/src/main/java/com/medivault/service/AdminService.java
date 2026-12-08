package com.medivault.service;

import com.medivault.entity.BreakGlassRequest;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import com.medivault.repository.BreakGlassRequestRepository;
import com.medivault.repository.MedicalRecordRepository;
import com.medivault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AdminService — handles hospital admin operations:
 *   - User management (list all users)
 *   - Break-glass emergency access flow
 *   - Audit log oversight
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository userRepository;
    private final BreakGlassRequestRepository breakGlassRequestRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final AuditLogService auditLogService;
    private final PatientService patientService;

    /**
     * Initiate a break-glass emergency access request.
     *
     * PROTOCOL:
     *   1. Admin A submits this request (status = PENDING)
     *   2. A DIFFERENT admin must call approveBreakGlass()
     *   3. Admin A CANNOT approve their own request
     *
     * @param adminUsername   The requesting admin's username
     * @param patientId       The patient whose records are needed
     * @param reason          Clinical justification (mandatory)
     * @return The created BreakGlassRequest
     */
    @Transactional
    public BreakGlassRequest requestBreakGlass(
        String adminUsername,
        Long patientId,
        String reason
    ) {
        User requestingAdmin = userRepository.findByUsername(adminUsername)
            .orElseThrow(() -> new RuntimeException("Admin not found: " + adminUsername));
        User patient = userRepository.findById(patientId)
            .orElseThrow(() -> new RuntimeException("Patient not found: " + patientId));

        // Validate patient is actually a PATIENT
        if (patient.getRole() != User.Role.PATIENT) {
            throw new RuntimeException("Target user is not a patient");
        }

        // Create the pending request
        BreakGlassRequest bgRequest = BreakGlassRequest.builder()
            .requestingAdmin(requestingAdmin)
            .patient(patient)
            .reason(reason)
            .build();

        BreakGlassRequest saved = breakGlassRequestRepository.save(bgRequest);

        log.warn("BREAK-GLASS REQUEST: Admin '{}' requested emergency access to patient '{}' records. Reason: {}",
            adminUsername, patient.getUsername(), reason);

        // Audit log the request — distinctly flagged
        auditLogService.log(requestingAdmin, "BREAK_GLASS_REQUESTED", null, patient, "SUCCESS",
            String.format("Emergency access requested for patient '%s'. Reason: %s",
                patient.getFullName(), reason), true);  // isBreakGlass = true

        return saved;
    }

    /**
     * A SECOND admin approves (or denies) a pending break-glass request.
     *
     * DUAL APPROVAL ENFORCEMENT:
     *   - The approving admin MUST be different from the requesting admin
     *   - This is the "two-person rule" — no single admin can self-authorize
     *
     * @param approvingAdminUsername The second admin's username
     * @param requestId              The break-glass request to act on
     * @param approve                true to approve, false to deny
     */
    @Transactional
    public BreakGlassRequest approveOrDenyBreakGlass(
        String approvingAdminUsername,
        Long requestId,
        boolean approve
    ) {
        User approvingAdmin = userRepository.findByUsername(approvingAdminUsername)
            .orElseThrow(() -> new RuntimeException("Admin not found: " + approvingAdminUsername));

        BreakGlassRequest request = breakGlassRequestRepository.findById(requestId)
            .orElseThrow(() -> new RuntimeException("Break-glass request not found: " + requestId));

        // CRITICAL SECURITY CHECK: Prevent self-approval
        if (request.getRequestingAdmin().getUsername().equals(approvingAdminUsername)) {
            throw new RuntimeException(
                "Security violation: Admin cannot approve their own break-glass request. " +
                "A different admin must approve."
            );
        }

        // Can only act on PENDING requests
        if (request.getStatus() != BreakGlassRequest.BreakGlassStatus.PENDING) {
            throw new RuntimeException("Request is already " + request.getStatus());
        }

        // Update request
        request.setApprovingAdmin(approvingAdmin);
        request.setResolvedAt(LocalDateTime.now());

        if (approve) {
            request.setStatus(BreakGlassRequest.BreakGlassStatus.APPROVED);
            // Grant a 1-hour access window
            request.setAccessExpiresAt(LocalDateTime.now().plusHours(1));

            log.warn("BREAK-GLASS APPROVED: Admin '{}' approved request #{} for patient '{}'",
                approvingAdminUsername, requestId, request.getPatient().getUsername());

            auditLogService.log(approvingAdmin, "BREAK_GLASS_APPROVED", null,
                request.getPatient(), "SUCCESS",
                String.format("Emergency access APPROVED for request #%d. Requester: %s. Patient: %s. " +
                    "Access window: 1 hour. Original reason: %s",
                    requestId,
                    request.getRequestingAdmin().getFullName(),
                    request.getPatient().getFullName(),
                    request.getReason()), true);  // isBreakGlass = true
        } else {
            request.setStatus(BreakGlassRequest.BreakGlassStatus.DENIED);

            log.warn("BREAK-GLASS DENIED: Admin '{}' denied request #{} for patient '{}'",
                approvingAdminUsername, requestId, request.getPatient().getUsername());

            auditLogService.log(approvingAdmin, "BREAK_GLASS_DENIED", null,
                request.getPatient(), "DENIED",
                String.format("Emergency access DENIED for request #%d. Requester: %s. Patient: %s.",
                    requestId,
                    request.getRequestingAdmin().getFullName(),
                    request.getPatient().getFullName()), true);
        }

        return breakGlassRequestRepository.save(request);
    }

    /**
     * Access patient records via an approved break-glass request.
     * Logs the access as a BREAK_GLASS event in the audit trail.
     */
    @Transactional
    public List<Map<String, Object>> breakGlassAccess(
        String adminUsername,
        Long requestId
    ) {
        User admin = userRepository.findByUsername(adminUsername)
            .orElseThrow(() -> new RuntimeException("Admin not found"));

        BreakGlassRequest request = breakGlassRequestRepository.findById(requestId)
            .orElseThrow(() -> new RuntimeException("Request not found"));

        // Validate: request must be APPROVED and within the access window
        if (request.getStatus() != BreakGlassRequest.BreakGlassStatus.APPROVED) {
            throw new RuntimeException("Request is not approved");
        }
        if (request.getAccessExpiresAt().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Break-glass access window has expired");
        }
        // Only the requesting admin can use an approved break-glass
        if (!request.getRequestingAdmin().getUsername().equals(adminUsername)) {
            throw new RuntimeException("Only the requesting admin can use this break-glass access");
        }

        User patient = request.getPatient();
        List<MedicalRecord> allRecords = medicalRecordRepository.findByPatientOrderByUploadTimestampDesc(patient);

        // Log the break-glass access — DISTINCTLY flagged in the audit trail
        auditLogService.log(admin, "BREAK_GLASS_ACCESS", null, patient, "SUCCESS",
            String.format("EMERGENCY ACCESS: Admin '%s' accessed ALL records of patient '%s' " +
                "via approved request #%d.",
                admin.getUsername(), patient.getFullName(), requestId), true);  // isBreakGlass = true

        log.warn("BREAK-GLASS ACCESS: Admin '{}' accessing records of patient '{}'",
            adminUsername, patient.getUsername());

        return allRecords.stream()
            .map(r -> patientService.decryptRecord(r))
            .collect(Collectors.toList());
    }

    /** Get all users for admin dashboard management */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllUsers() {
        return userRepository.findAll().stream()
            .map(u -> Map.of(
                "id", (Object) u.getId(),
                "username", u.getUsername(),
                "fullName", u.getFullName(),
                "role", u.getRole().name(),
                "email", u.getEmail() != null ? u.getEmail() : "",
                "specialty", u.getSpecialty() != null ? u.getSpecialty() : "",
                "createdAt", u.getCreatedAt().toString()
            ))
            .collect(Collectors.toList());
    }

    /** Get all pending break-glass requests (for the "Pending Approvals" panel) */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getPendingBreakGlassRequests() {
        return breakGlassRequestRepository
            .findByStatusOrderByRequestedAtDesc(BreakGlassRequest.BreakGlassStatus.PENDING)
            .stream()
            .map(r -> Map.of(
                "id", (Object) r.getId(),
                "requestingAdminName", r.getRequestingAdmin().getFullName(),
                "patientName", r.getPatient().getFullName(),
                "reason", r.getReason(),
                "requestedAt", r.getRequestedAt().toString(),
                "status", r.getStatus().name()
            ))
            .collect(Collectors.toList());
    }

    /** Get all break-glass requests (for admin history view) */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllBreakGlassRequests() {
        return breakGlassRequestRepository.findAll().stream()
            .sorted((a, b) -> b.getRequestedAt().compareTo(a.getRequestedAt()))
            .map(r -> Map.of(
                "id", (Object) r.getId(),
                "requestingAdminName", r.getRequestingAdmin().getFullName(),
                "approvingAdminName", r.getApprovingAdmin() != null ? r.getApprovingAdmin().getFullName() : "N/A",
                "patientName", r.getPatient().getFullName(),
                "reason", r.getReason(),
                "status", r.getStatus().name(),
                "requestedAt", r.getRequestedAt().toString(),
                "resolvedAt", r.getResolvedAt() != null ? r.getResolvedAt().toString() : "Pending",
                "accessExpiresAt", r.getAccessExpiresAt() != null ? r.getAccessExpiresAt().toString() : "N/A"
            ))
            .collect(Collectors.toList());
    }
}
