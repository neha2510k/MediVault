package com.medivault.controller;

import com.medivault.dto.JwtResponse;
import com.medivault.dto.LoginRequest;
import com.medivault.dto.RegisterRequest;
import com.medivault.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * AuthController — public endpoints for user registration and login.
 *
 * These endpoints are configured as PERMIT_ALL in SecurityConfig —
 * no JWT token is required to access them.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /**
     * POST /api/auth/register
     * Register a new user (Patient, Doctor, or HospitalAdmin).
     *
     * Request body: { username, password, email, fullName, role, specialty? }
     * Response: { token, userId, username, fullName, role }
     *
     * @Valid triggers Bean Validation on the request DTO.
     * If validation fails, Spring returns 400 Bad Request automatically.
     */
    @PostMapping("/register")
    public ResponseEntity<JwtResponse> register(@Valid @RequestBody RegisterRequest request) {
        JwtResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * POST /api/auth/login
     * Authenticate with username and password; receive a JWT token.
     *
     * Request body: { username, password }
     * Response: { token, tokenType: "Bearer", userId, username, fullName, role }
     */
    @PostMapping("/login")
    public ResponseEntity<JwtResponse> login(@Valid @RequestBody LoginRequest request) {
        JwtResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/auth/health
     * Simple health check — useful for verifying the server is running.
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
            "status", "UP",
            "service", "MediVault Backend",
            "version", "1.0.0"
        ));
    }
}
