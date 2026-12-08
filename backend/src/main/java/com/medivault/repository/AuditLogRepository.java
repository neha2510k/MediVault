package com.medivault.repository;

import com.medivault.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * AuditLogRepository — APPEND-ONLY data access for the hash-chained audit log.
 *
 * IMPORTANT: This repository intentionally exposes NO update or delete methods.
 * The audit log must remain immutable — only INSERT operations are permitted.
 * Spring Data JPA's inherited save() only performs inserts for new entities
 * (those with null id), so the default behavior is safe.
 *
 * To further enforce immutability in production, use DB-level permissions:
 *   GRANT INSERT, SELECT ON audit_logs TO 'medivault_app'@'localhost';
 *   (No UPDATE or DELETE privileges)
 */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /**
     * Get the most recent audit log entry.
     * Used when appending a new entry — we need the previous entry's hash
     * to form the hash chain link.
     *
     * "ORDER BY id DESC" ensures we get the true last entry.
     */
    @Query("SELECT a FROM AuditLog a ORDER BY a.id DESC LIMIT 1")
    Optional<AuditLog> findLatestEntry();

    /**
     * Get all audit log entries ordered by ID ascending.
     * Used for hash chain verification — must process in insertion order.
     *
     * Pageable allows the admin UI to page through large logs efficiently.
     */
    Page<AuditLog> findAllByOrderByIdAsc(Pageable pageable);

    /**
     * Get paginated audit log for display (newest first for the UI).
     */
    Page<AuditLog> findAllByOrderByTimestampDesc(Pageable pageable);

    /**
     * Count total audit log entries — for admin dashboard stats.
     */
    long count();
}
