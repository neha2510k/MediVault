package com.medivault.service;

import com.medivault.config.JwtTokenProvider;
import com.medivault.dto.JwtResponse;
import com.medivault.dto.LoginRequest;
import com.medivault.dto.RegisterRequest;
import com.medivault.entity.User;
import com.medivault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AuthService — handles user registration and login.
 *
 * REGISTRATION FLOW:
 *   1. Validate that username and email aren't already taken
 *   2. Hash the password with BCrypt
 *   3. Save the new User to MySQL
 *   4. Return a JWT token (auto-login after registration)
 *
 * LOGIN FLOW:
 *   1. AuthenticationManager delegates to DaoAuthenticationProvider
 *   2. DaoAuthenticationProvider calls UserDetailsServiceImpl.loadUserByUsername()
 *   3. BCrypt comparison: provided password vs stored hash
 *   4. On success: JwtTokenProvider generates a signed JWT
 *   5. JWT returned to client — stored in browser localStorage/sessionStorage
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;
    private final AuditLogService auditLogService;

    /**
     * Register a new user (Patient, Doctor, or HospitalAdmin).
     *
     * @param request Registration details
     * @return JWT response for immediate login after registration
     */
    @Transactional
    public JwtResponse register(RegisterRequest request) {
        // Validate uniqueness before creating the user
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new RuntimeException("Username '" + request.getUsername() + "' is already taken");
        }
        if (request.getEmail() != null && userRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("Email '" + request.getEmail() + "' is already registered");
        }

        // Build the User entity, hashing the password with BCrypt
        User user = User.builder()
            .username(request.getUsername())
            .email(request.getEmail())
            .passwordHash(passwordEncoder.encode(request.getPassword()))  // BCrypt hash
            .role(request.getRole())
            .fullName(request.getFullName())
            .specialty(request.getSpecialty())
            .build();

        // Persist to MySQL
        User savedUser = userRepository.save(user);
        log.info("Registered new user: {} (role: {})", savedUser.getUsername(), savedUser.getRole());

        // Log registration event (audit trail starts from day 1)
        auditLogService.log(savedUser, "USER_REGISTERED", null, null, "SUCCESS",
            "New user registered with role: " + savedUser.getRole(), false);

        // Generate JWT for immediate login
        String token = jwtTokenProvider.generateToken(
            savedUser.getId(),
            savedUser.getUsername(),
            savedUser.getRole().name()
        );

        return new JwtResponse(token, savedUser.getId(), savedUser.getUsername(),
            savedUser.getFullName(), savedUser.getRole().name());
    }

    /**
     * Authenticate a user and issue a JWT token.
     *
     * @param request Login credentials (username + password)
     * @return JWT response with token and user metadata
     */
    public JwtResponse login(LoginRequest request) {
        // AuthenticationManager performs credential verification:
        //   1. Loads user from DB via UserDetailsServiceImpl
        //   2. Compares BCrypt(providedPassword) with stored hash
        //   3. Throws BadCredentialsException if mismatch
        Authentication authentication = authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                request.getUsername(),
                request.getPassword()
            )
        );

        // Authentication succeeded — load the full user entity for JWT generation
        User user = userRepository.findByUsername(request.getUsername())
            .orElseThrow(() -> new RuntimeException("User not found after authentication"));

        // Generate signed JWT token
        String token = jwtTokenProvider.generateToken(
            user.getId(),
            user.getUsername(),
            user.getRole().name()
        );

        log.info("User '{}' logged in successfully", user.getUsername());

        // Log successful login
        auditLogService.log(user, "LOGIN", null, null, "SUCCESS",
            "User logged in", false);

        return new JwtResponse(token, user.getId(), user.getUsername(),
            user.getFullName(), user.getRole().name());
    }
}
