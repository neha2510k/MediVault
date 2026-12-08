-- ════════════════════════════════════════════════════════════════════
-- MediVault Database Schema
-- Run this ONCE to create the database.
-- After this, set spring.jpa.hibernate.ddl-auto=update in
-- application.properties and Spring Boot will manage the tables.
-- ════════════════════════════════════════════════════════════════════

CREATE DATABASE IF NOT EXISTS medivault_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE medivault_db;

-- ─── Users ────────────────────────────────────────────────────────
-- Stores all users: patients, doctors, and hospital admins.
-- Passwords stored as BCrypt hashes (never plaintext).
CREATE TABLE IF NOT EXISTS users (
    id          BIGINT          NOT NULL AUTO_INCREMENT,
    username    VARCHAR(50)     NOT NULL UNIQUE,
    email       VARCHAR(100)    UNIQUE,
    password_hash VARCHAR(255)  NOT NULL,
    role        ENUM('PATIENT', 'DOCTOR', 'HOSPITAL_ADMIN') NOT NULL,
    full_name   VARCHAR(100)    NOT NULL,
    specialty   VARCHAR(100),               -- Null for non-doctors
    created_at  DATETIME        NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_users_role (role)
);

-- ─── Medical Records (AES-256-GCM encrypted at rest) ─────────────
-- Title and content are encrypted. IV is stored per record.
-- The AES master key is in application.properties (never in this table).
CREATE TABLE IF NOT EXISTS medical_records (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    patient_id          BIGINT      NOT NULL,
    title_encrypted     TEXT        NOT NULL,    -- AES-GCM ciphertext, Base64
    content_encrypted   LONGTEXT,               -- AES-GCM ciphertext, Base64
    encryption_iv       VARCHAR(32) NOT NULL,   -- Base64-encoded 12-byte IV
    category            ENUM(
        'LAB_REPORT', 'PRESCRIPTION', 'RADIOLOGY',
        'SURGICAL_NOTES', 'VACCINATION', 'GENERAL_CHECKUP',
        'MENTAL_HEALTH', 'DENTAL'
    ) NOT NULL,
    file_path           VARCHAR(500),           -- UUID-named file on filesystem
    original_filename   VARCHAR(255),
    upload_timestamp    DATETIME    NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (patient_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_records_patient (patient_id),
    INDEX idx_records_category (category)
);

-- ─── Consents ────────────────────────────────────────────────────
-- Fine-grained, time-limited, revocable consent grants.
-- A doctor can only see a specific category of a patient's records
-- if there is an active, non-expired, non-revoked consent here.
CREATE TABLE IF NOT EXISTS consents (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    patient_id      BIGINT      NOT NULL,
    doctor_id       BIGINT      NOT NULL,
    record_category ENUM(
        'LAB_REPORT', 'PRESCRIPTION', 'RADIOLOGY',
        'SURGICAL_NOTES', 'VACCINATION', 'GENERAL_CHECKUP',
        'MENTAL_HEALTH', 'DENTAL'
    ) NOT NULL,
    valid_from      DATETIME    NOT NULL,
    valid_until     DATETIME    NOT NULL,
    revoked_at      DATETIME,               -- Set when patient revokes
    is_active       BOOLEAN     NOT NULL DEFAULT TRUE,
    granted_at      DATETIME    NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (patient_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (doctor_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_consent_patient (patient_id),
    INDEX idx_consent_doctor (doctor_id)
);

-- ─── Audit Logs (Immutable, Hash-Chained) ────────────────────────
-- IMPORTANT: DO NOT DELETE OR UPDATE ROWS in this table.
-- Hash chaining makes tampering detectable:
--   entry_hash = SHA256(id | timestamp | actor_id | action_type | outcome | previous_hash)
--   previous_hash of entry N = entry_hash of entry (N-1)
--   first entry: previous_hash = 'GENESIS'
CREATE TABLE IF NOT EXISTS audit_logs (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    timestamp           DATETIME    NOT NULL,
    actor_id            BIGINT      NOT NULL,
    action_type         VARCHAR(50) NOT NULL,   -- e.g., RECORD_ACCESS_GRANTED
    target_record_id    BIGINT,                 -- FK to medical_records (null if N/A)
    target_user_id      BIGINT,                 -- FK to users (null if N/A)
    outcome             VARCHAR(20) NOT NULL,   -- SUCCESS or DENIED
    details             TEXT,
    previous_hash       VARCHAR(64) NOT NULL,   -- SHA-256 of previous entry
    entry_hash          VARCHAR(64) NOT NULL,   -- SHA-256 of this entry
    is_break_glass      BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    FOREIGN KEY (actor_id) REFERENCES users(id),
    FOREIGN KEY (target_record_id) REFERENCES medical_records(id) ON DELETE SET NULL,
    FOREIGN KEY (target_user_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_audit_actor (actor_id),
    INDEX idx_audit_timestamp (timestamp)
    -- NOTE: No UPDATE or DELETE privileges should be granted to the app DB user
);

-- ─── Break-Glass Requests ─────────────────────────────────────────
-- Emergency access protocol with dual-admin approval.
-- Self-approval is prevented in application code (AdminService.java).
CREATE TABLE IF NOT EXISTS break_glass_requests (
    id                      BIGINT      NOT NULL AUTO_INCREMENT,
    requesting_admin_id     BIGINT      NOT NULL,
    approving_admin_id      BIGINT,             -- Null until another admin acts
    patient_id              BIGINT      NOT NULL,
    reason                  TEXT        NOT NULL,
    status                  ENUM('PENDING', 'APPROVED', 'DENIED') NOT NULL DEFAULT 'PENDING',
    requested_at            DATETIME    NOT NULL,
    resolved_at             DATETIME,
    access_expires_at       DATETIME,           -- requestedAt + 1 hour on approval
    PRIMARY KEY (id),
    FOREIGN KEY (requesting_admin_id) REFERENCES users(id),
    FOREIGN KEY (approving_admin_id) REFERENCES users(id),
    FOREIGN KEY (patient_id) REFERENCES users(id),
    INDEX idx_bg_status (status)
);
