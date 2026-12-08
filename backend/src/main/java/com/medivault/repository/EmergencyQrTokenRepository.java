package com.medivault.repository;

import com.medivault.entity.EmergencyQrToken;
import com.medivault.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * EmergencyQrTokenRepository — data access for emergency QR tokens.
 *
 * Design decisions:
 *   - findByToken(): used on every QR scan to validate the token
 *   - findActiveByPatient(): used to check if patient already has a valid token
 *     before generating a new one (avoids unnecessary token proliferation)
 *   - deactivateAllForPatient(): called before issuing a new token, ensuring
 *     only one active token per patient at all times
 */
@Repository
public interface EmergencyQrTokenRepository extends JpaRepository<EmergencyQrToken, Long> {

    /**
     * Look up a token by its UUID string.
     * Used on every scan: POST /api/qr/scan/critical and /api/qr/scan/full
     */
    Optional<EmergencyQrToken> findByToken(String token);

    /**
     * Find the currently active token for a patient.
     * Used when a patient visits /patient/qr — if they already have a valid
     * active token, return it instead of generating a new one.
     */
    @Query("SELECT t FROM EmergencyQrToken t WHERE t.patient = :patient AND t.active = true ORDER BY t.createdAt DESC LIMIT 1")
    Optional<EmergencyQrToken> findActiveByPatient(User patient);

    /**
     * Deactivate all existing tokens for a patient before issuing a new one.
     * This implements the "one active token per patient" invariant.
     * Called during token regeneration.
     */
    @Modifying
    @Query("UPDATE EmergencyQrToken t SET t.active = false WHERE t.patient = :patient")
    void deactivateAllForPatient(User patient);
}
