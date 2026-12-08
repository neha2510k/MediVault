package com.medivault.repository;

import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * MedicalRecordRepository — data access for encrypted medical records.
 *
 * All patient/doctor-facing queries filter out soft-deleted records
 * (deleted = true). Physical rows are never deleted so the audit chain
 * stays intact.
 */
@Repository
public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    /**
     * Fetch all NON-DELETED records belonging to a specific patient.
     * Used in PatientService to show a patient their own records.
     * Ordered by uploadTimestamp descending so newest appear first.
     */
    List<MedicalRecord> findByPatientAndDeletedFalseOrderByUploadTimestampDesc(User patient);

    /**
     * Fetch NON-DELETED records for a patient filtered by category.
     * Used in DoctorService — only returns records in the consented category
     * that have NOT been soft-deleted.
     *
     * SQL equivalent:
     *   SELECT * FROM medical_records
     *   WHERE patient_id = ? AND category = ? AND deleted = false
     *   ORDER BY upload_timestamp DESC
     */
    List<MedicalRecord> findByPatientAndCategoryAndDeletedFalseOrderByUploadTimestampDesc(
        User patient,
        MedicalRecord.RecordCategory category
    );

    /**
     * Find a specific NON-DELETED record by ID that belongs to a given patient.
     * Used for ownership verification before edit/delete operations:
     * if this returns empty, either the record doesn't exist, is already deleted,
     * or belongs to a different patient — all treated as access denied.
     */
    Optional<MedicalRecord> findByIdAndPatientAndDeletedFalse(Long id, User patient);

    /**
     * Fetch ALL records for a patient (including soft-deleted), ordered newest first.
     * Used ONLY by the break-glass emergency access flow in AdminService, where an
     * approved admin may need to see the complete historical record set.
     */
    List<MedicalRecord> findByPatientOrderByUploadTimestampDesc(User patient);

    /**
     * Count records by patient and category (excludes deleted).
     * Useful for the admin dashboard overview stats.
     */
    long countByPatientAndCategory(User patient, MedicalRecord.RecordCategory category);
}
