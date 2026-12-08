package com.medivault.repository;

import com.medivault.entity.BreakGlassRequest;
import com.medivault.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * BreakGlassRequestRepository — data access for emergency access requests.
 */
@Repository
public interface BreakGlassRequestRepository extends JpaRepository<BreakGlassRequest, Long> {

    /**
     * Find all PENDING requests (awaiting second admin approval).
     * Used in the admin dashboard "Pending Approvals" panel.
     */
    List<BreakGlassRequest> findByStatusOrderByRequestedAtDesc(BreakGlassRequest.BreakGlassStatus status);

    /**
     * Find all requests made by a specific admin.
     * Used to show an admin their own request history.
     */
    List<BreakGlassRequest> findByRequestingAdminOrderByRequestedAtDesc(User requestingAdmin);

    /**
     * Find all requests targeting a specific patient.
     * Used in the patient's audit view (they can see who requested break-glass on them).
     */
    List<BreakGlassRequest> findByPatientOrderByRequestedAtDesc(User patient);
}
