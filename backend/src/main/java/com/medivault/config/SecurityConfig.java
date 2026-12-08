package com.medivault.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * SecurityConfig — the central Spring Security configuration for MediVault.
 *
 * KEY CONCEPTS (for viva):
 * ─────────────────────────────────────────────────────────────────
 * 1. STATELESS SESSION: We use JWT tokens instead of server-side sessions.
 *    SessionCreationPolicy.STATELESS means Spring Security never creates
 *    an HttpSession — perfect for REST APIs consumed by React SPAs.
 *
 * 2. CSRF DISABLED: CSRF (Cross-Site Request Forgery) protection is needed
 *    for cookie-based sessions. Since we use JWT in headers (not cookies),
 *    CSRF is not applicable and we disable it.
 *
 * 3. ROLE-BASED ACCESS CONTROL (RBAC): The security filter chain defines
 *    which roles can access which URL patterns. For fine-grained method-level
 *    access, we use @PreAuthorize annotations on service methods.
 *
 * 4. BCrypt PASSWORD HASHING: BCrypt is an adaptive hash function designed
 *    for password storage. It incorporates a "salt" (random data) automatically
 *    and has a configurable "cost factor" (default 10 rounds). This makes
 *    rainbow table attacks infeasible.
 *
 * 5. DaoAuthenticationProvider: Links Spring Security's authentication
 *    system to our UserDetailsServiceImpl and BCrypt encoder.
 * ─────────────────────────────────────────────────────────────────
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)  // Enables @PreAuthorize on methods
@RequiredArgsConstructor
public class SecurityConfig {

    private final UserDetailsServiceImpl userDetailsService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    /**
     * BCryptPasswordEncoder — used to hash passwords on registration
     * and verify them on login.
     *
     * Strength parameter (10): number of hashing rounds = 2^10 = 1024 iterations.
     * Higher = more secure but slower. 10 is the industry-standard default.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    /**
     * DaoAuthenticationProvider — Spring Security's built-in provider that:
     *   1. Calls userDetailsService.loadUserByUsername() to get the user
     *   2. Uses passwordEncoder to verify the provided password against the hash
     */
    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    /**
     * AuthenticationManager — the Spring Security component that orchestrates
     * the authentication process. We expose it as a Bean so AuthService
     * can call authenticate() during login.
     */
    @Bean
    public AuthenticationManager authenticationManager(
        AuthenticationConfiguration config
    ) throws Exception {
        return config.getAuthenticationManager();
    }

    /**
     * SecurityFilterChain — defines the security rules for all HTTP requests.
     *
     * URL Authorization Rules:
     *   /api/auth/**     → Public (login, register — no authentication needed)
     *   /api/patient/**  → PATIENT role only
     *   /api/doctor/**   → DOCTOR role only
     *   /api/admin/**    → HOSPITAL_ADMIN role only
     *   /api/consent/**  → PATIENT role (managing their own consents)
     *   /api/audit/**    → HOSPITAL_ADMIN role (audit log viewer)
     *   All others       → Must be authenticated (any role)
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // Disable CSRF: not needed for stateless JWT-based APIs
            .csrf(AbstractHttpConfigurer::disable)

            // Configure URL-based authorization rules
            .authorizeHttpRequests(auth -> auth
                // Public endpoints — no JWT required
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()  // CORS preflight

                // Role-specific endpoints
                .requestMatchers("/api/patient/**").hasRole("PATIENT")
                .requestMatchers("/api/doctor/**").hasRole("DOCTOR")
                .requestMatchers("/api/admin/**").hasRole("HOSPITAL_ADMIN")
                .requestMatchers("/api/consent/**").hasRole("PATIENT")
                .requestMatchers("/api/audit/**").hasRole("HOSPITAL_ADMIN")

                // QR Emergency Access:
                //   /api/qr/token   → PATIENT only (generating their own QR token)
                //   /api/qr/scan/** → any authenticated user (doctor/admin scanning in emergency)
                .requestMatchers("/api/qr/token").hasRole("PATIENT")
                .requestMatchers("/api/qr/scan/**").authenticated()

                // All other requests require authentication (any role)
                .anyRequest().authenticated()
            )

            // STATELESS: don't create or use HTTP sessions
            // Every request must carry a valid JWT
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )

            // Register our authentication provider
            .authenticationProvider(authenticationProvider())

            // Add JWT filter BEFORE Spring Security's standard username/password filter.
            // This ensures JWT is checked first on every request.
            .addFilterBefore(jwtAuthenticationFilter,
                UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
