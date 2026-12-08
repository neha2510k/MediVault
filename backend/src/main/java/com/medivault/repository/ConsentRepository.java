package com.medivault.repository;

import com.medivault.entity.Consent;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * ConsentRepository — data access for consent grants.
 */
@Repository
public interface ConsentRepository extends JpaRepository<Consent, Long> {

    /**
     * Find all consents granted by a specific patient.
     * Used in the patient dashboard to show who has access to what.
     */
    List<Consent> findByPatientOrderByGrantedAtDesc(User patient);

    /**
     * Find all active consents for a specific patient-doctor pair and category.
     *
     * ACTIVE CONSENT DEFINITION:
     *   isActive = true
     *   AND revokedAt IS NULL           (not manually revoked)
     *   AND validFrom <= :now           (already started)
     *   AND validUntil >= :now          (not yet expired)
     *
     * This is the core consent check used before every doctor record access.
     *
     * @Query with JPQL: more readable than method name for complex queries.
     */
    @Query("""
        SELECT c FROM Consent c
        WHERE c.patient = :patient
          AND c.doctor = :doctor
          AND c.recordCategory = :category
          AND c.active = true
          AND c.revokedAt IS NULL
          AND c.validFrom <= :now
          AND c.validUntil >= :now
        """)
    Optional<Consent> findActiveConsent(
        @Param("patient") User patient,
        @Param("doctor") User doctor,
        @Param("category") MedicalRecord.RecordCategory category,
        @Param("now") LocalDateTime now
    );

    /**
     * Find all currently active consents for a patient (for dashboard display).
     */
    @Query("""
        SELECT c FROM Consent c
        WHERE c.patient = :patient
          AND c.active = true
          AND c.revokedAt IS NULL
          AND c.validUntil >= :now
        ORDER BY c.validUntil ASC
        """)
    List<Consent> findAllActiveConsentsForPatient(
        @Param("patient") User patient,
        @Param("now") LocalDateTime now
    );

    /**
     * Find all consents granted to a specific doctor (active or not).
     * Used on the doctor dashboard to show their access permissions.
     */
    List<Consent> findByDoctorOrderByGrantedAtDesc(User doctor);
}
