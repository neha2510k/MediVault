package com.medivault.repository;

import com.medivault.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * UserRepository — Spring Data JPA repository for User entity.
 *
 * Spring Data JPA automatically generates the implementation at runtime —
 * no SQL needed for standard CRUD operations.
 *
 * JpaRepository<User, Long>:
 *   - User: the entity type
 *   - Long: the type of the primary key (id)
 *
 * Provides out-of-the-box: save(), findById(), findAll(), deleteById(), etc.
 */
@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Find a user by their username.
     * Used during login: Spring Security calls this to load user details.
     *
     * Spring Data JPA generates: SELECT * FROM users WHERE username = ?
     */
    Optional<User> findByUsername(String username);

    /**
     * Check if a username is already taken (for registration validation).
     * More efficient than findByUsername() — doesn't load the full entity.
     */
    boolean existsByUsername(String username);

    /**
     * Check if an email is already registered.
     * Used during registration to prevent duplicate email accounts.
     */
    boolean existsByEmail(String email);
}
