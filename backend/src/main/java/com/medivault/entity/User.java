package com.medivault.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * User entity — represents all system users: Patient, Doctor, HospitalAdmin.
 *
 * Role is stored as an enum (string) in the DB. Spring Security uses this
 * to enforce role-based access control (RBAC) on API endpoints.
 *
 * Passwords are stored as BCrypt hashes — never plain text.
 */
@Entity
@Table(name = "users")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Login username — must be unique across all users */
    @Column(nullable = false, unique = true, length = 50)
    private String username;

    /** Email address — optional but unique if provided */
    @Column(unique = true, length = 100)
    private String email;

    /** BCrypt-hashed password (Spring Security's BCryptPasswordEncoder) */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    /**
     * User role — determines which dashboards and endpoints are accessible:
     *   PATIENT: can upload records, grant/revoke consent
     *   DOCTOR: can view records for which they have active consent
     *   HOSPITAL_ADMIN: can view audit logs, manage users, trigger break-glass
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    /** Display name (full name) for UI */
    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    /**
     * Medical specialty — only relevant for DOCTOR role.
     * Example: "Cardiology", "Orthopedics"
     */
    @Column(length = 100)
    private String specialty;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** Set creation timestamp automatically before first persist */
    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }

    /** Roles enum — used for JWT claims and Spring Security authorities */
    public enum Role {
        PATIENT,
        DOCTOR,
        HOSPITAL_ADMIN
    }
}
