package com.medivault.service;

import com.medivault.entity.AuditLog;
import com.medivault.entity.MedicalRecord;
import com.medivault.entity.User;
import com.medivault.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * AuditLogService — the heart of MediVault's tamper-evident audit system.
 *
 * HASH CHAIN ALGORITHM (for viva):
 * ─────────────────────────────────────────────────────────────────
 * Think of it like a blockchain (but simpler):
 *
 * Entry 1 (Genesis):
 *   previous_hash = "GENESIS"
 *   data = "1|2025-01-01T10:00|actor=1|action=LOGIN|SUCCESS|GENESIS"
 *   entry_hash = SHA256(data) = "abc123..."
 *
 * Entry 2:
 *   previous_hash = "abc123..."   ← points to Entry 1's hash
 *   data = "2|2025-01-01T10:05|actor=2|action=RECORD_UPLOADED|SUCCESS|abc123..."
 *   entry_hash = SHA256(data) = "def456..."
 *
 * Entry 3:
 *   previous_hash = "def456..."   ← points to Entry 2's hash
 *   ...and so on
 *
 * TAMPERING DETECTION:
 * If someone modifies Entry 2 (e.g., changes actorId to cover tracks):
 *   - Recomputed hash of Entry 2 ≠ stored entry_hash of Entry 2
 *   - OR: Entry 3's previous_hash ≠ recomputed hash of Entry 2
 *   - Either way: integrity violation detected at Entry 2
 *
 * JAVA SHA-256:
 *   MessageDigest.getInstance("SHA-256") — standard Java crypto API
 *   Output: 32 bytes → formatted as 64-character hex string
 * ─────────────────────────────────────────────────────────────────
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    /**
     * Append a new entry to the hash-chained audit log.
     *
     * This method is called from every service method that performs
     * a security-relevant action (access, upload, consent, break-glass).
     *
     * IMPORTANT: @Transactional ensures this is atomic —
     * if saving fails, the entire action (not just the log) rolls back.
     * This prevents actions from happening without an audit record.
     *
     * @param actor         The user performing the action
     * @param actionType    What happened (e.g., "RECORD_ACCESS_GRANTED")
     * @param targetRecord  The record accessed (null if not applicable)
     * @param targetUser    The user affected (e.g., doctor for consent events)
     * @param outcome       "SUCCESS" or "DENIED"
     * @param details       Human-readable event description
     * @param isBreakGlass  True for emergency access events
     */
    @Transactional
    public AuditLog log(
        User actor,
        String actionType,
        MedicalRecord targetRecord,
        User targetUser,
        String outcome,
        String details,
        boolean isBreakGlass
    ) {
        // Step 1: Find the last audit log entry to get its hash
        Optional<AuditLog> lastEntry = auditLogRepository.findLatestEntry();
        String previousHash = lastEntry
            .map(AuditLog::getEntryHash)
            .orElse("GENESIS");  // First entry in the chain

        // Step 2: Build the new audit log entry (without entry_hash yet)
        LocalDateTime now = LocalDateTime.now();
        AuditLog entry = AuditLog.builder()
            .timestamp(now)
            .actor(actor)
            .actionType(actionType)
            .targetRecord(targetRecord)
            .targetUser(targetUser)
            .outcome(outcome)
            .details(details)
            .previousHash(previousHash)
            .breakGlass(isBreakGlass)
            .entryHash("PENDING")  // Temporary; replaced after ID is assigned
            .build();

        // Step 3: Save to get the auto-generated ID from MySQL.
        // (We need the ID to include in the hash so the hash ties to this specific row.)
        AuditLog savedEntry = auditLogRepository.save(entry);

        // TIMESTAMP PRECISION FIX:
        // MySQL DATETIME(6) stores microsecond precision (6 decimal places).
        // Java LocalDateTime has nanosecond precision (9 decimal places).
        //
        // Problem: if we hash the nanosecond timestamp but MySQL truncates it to
        // microseconds on write, then verification (which re-reads from MySQL) will
        // use a microsecond timestamp → different string → different hash → false tamper.
        //
        // Fix: truncate the timestamp to microseconds BEFORE hashing.
        // This mirrors exactly what MySQL stores, so hashing at write-time and at
        // verification-time both use the same precision.
        LocalDateTime microsTs = savedEntry.getTimestamp().truncatedTo(ChronoUnit.MICROS);
        savedEntry.setTimestamp(microsTs);

        // Step 4: Compute the final entry hash using the microsecond-precision timestamp.
        // Formula: SHA256(id + "|" + timestamp + "|" + actorId + "|" + actionType + "|" + outcome + "|" + previousHash)
        String entryHash = computeHash(savedEntry, previousHash);

        // Step 5: Update the entry with the computed hash.
        savedEntry.setEntryHash(entryHash);
        auditLogRepository.save(savedEntry);

        log.debug("Audit logged: [{}] {} by {} → {}", actionType, outcome,
            actor.getUsername(), entryHash.substring(0, 8) + "...");

        return savedEntry;
    }

    /**
     * Compute the SHA-256 hash for an audit log entry.
     *
     * Hash input string: "id|timestamp|actorId|actionType|outcome|previousHash"
     * This ties the hash to:
     *   - The specific row (id)
     *   - When it happened (timestamp)
     *   - Who did it (actorId)
     *   - What they did (actionType)
     *   - Whether it succeeded (outcome)
     *   - The chain link (previousHash)
     *
     * Changing ANY of these fields invalidates the hash.
     */
    private String computeHash(AuditLog entry, String previousHash) {
        String data = entry.getId() + "|"
            + entry.getTimestamp().toString() + "|"
            + entry.getActor().getId() + "|"
            + entry.getActionType() + "|"
            + entry.getOutcome() + "|"
            + previousHash;

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            // Convert bytes to 64-character hex string
            return HexFormat.of().formatHex(hashBytes);
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 computation failed", e);
        }
    }

    /**
     * Verify the integrity of the entire audit log hash chain.
     *
     * Steps:
     *   1. Load ALL entries ordered by ID ascending
     *   2. For each entry, recompute what the hash SHOULD be
     *   3. Compare recomputed hash to stored entry_hash
     *   4. If ANY mismatch: tampering detected
     *
     * @return VerificationResult with overall status and first tampered entry (if any)
     */
    @Transactional(readOnly = true)
    public VerificationResult verifyChainIntegrity() {
        // Load all entries in order (page by page for large logs)
        List<AuditLog> allEntries = auditLogRepository.findAll();
        allEntries.sort((a, b) -> a.getId().compareTo(b.getId()));

        if (allEntries.isEmpty()) {
            return new VerificationResult(true, "Chain is empty — no tampering", -1L);
        }

        String expectedPreviousHash = "GENESIS";

        for (AuditLog entry : allEntries) {
            // Verify the previous_hash pointer is correct
            if (!entry.getPreviousHash().equals(expectedPreviousHash)) {
                return new VerificationResult(false,
                    "Chain break at entry " + entry.getId() +
                    ": expected previous_hash=" + expectedPreviousHash +
                    " but found=" + entry.getPreviousHash(),
                    entry.getId());
            }

            // Recompute what this entry's hash should be
            String recomputedHash = computeHash(entry, expectedPreviousHash);

            // Compare with stored hash
            if (!recomputedHash.equals(entry.getEntryHash())) {
                return new VerificationResult(false,
                    "Tampered entry detected at id=" + entry.getId() +
                    ": stored_hash=" + entry.getEntryHash() +
                    " recomputed=" + recomputedHash,
                    entry.getId());
            }

            // Advance the chain
            expectedPreviousHash = entry.getEntryHash();
        }

        return new VerificationResult(true,
            "Chain intact — " + allEntries.size() + " entries verified", -1L);
    }

    /**
     * Get paginated audit log entries for admin display (newest first).
     */
    @Transactional(readOnly = true)
    public Page<AuditLog> getAuditLog(int page, int size) {
        return auditLogRepository.findAllByOrderByTimestampDesc(PageRequest.of(page, size));
    }

    /** Result of hash chain verification */
    public record VerificationResult(boolean valid, String message, Long tamperedEntryId) {}
}
