package com.medivault.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * JwtAuthenticationFilter — intercepts every HTTP request to extract and
 * validate the JWT token from the Authorization header.
 *
 * HOW SPRING SECURITY FILTERS WORK (for viva):
 * ─────────────────────────────────────────────────────────────────
 * Spring Security maintains a FilterChain — a sequence of filters through
 * which every HTTP request passes. This filter runs BEFORE the request
 * reaches any controller.
 *
 * Flow:
 *   HTTP Request
 *     → JwtAuthenticationFilter (this class)
 *         → Extract "Authorization: Bearer <token>" header
 *         → Validate token (signature + expiry)
 *         → Set SecurityContext (marks request as authenticated)
 *     → Controller (now knows WHO is making the request)
 *
 * OncePerRequestFilter: Spring guarantees this filter runs exactly ONCE
 * per request — important for correctness, even in async scenarios.
 *
 * SecurityContextHolder: Thread-local storage where Spring Security keeps
 * the current user's authentication for the duration of the request.
 * Once set here, @PreAuthorize and hasRole() checks work automatically.
 * ─────────────────────────────────────────────────────────────────
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {

        try {
            // Step 1: Extract JWT from the Authorization header
            String token = extractJwtFromRequest(request);

            if (token != null && jwtTokenProvider.validateToken(token)) {
                // Step 2: Parse user identity from token (no DB lookup needed!)
                Long userId = jwtTokenProvider.getUserIdFromToken(token);
                String username = jwtTokenProvider.getUsernameFromToken(token);
                String role = jwtTokenProvider.getRoleFromToken(token);

                // Step 3: Build Spring Security authority from role
                // Spring Security expects roles prefixed with "ROLE_"
                // e.g., "PATIENT" → "ROLE_PATIENT"
                List<SimpleGrantedAuthority> authorities =
                    List.of(new SimpleGrantedAuthority("ROLE_" + role));

                // Step 4: Create authentication token with user details
                // UsernamePasswordAuthenticationToken is Spring Security's
                // standard Authentication implementation
                UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                        username,    // principal (who they claim to be)
                        null,        // credentials (null: already verified by JWT)
                        authorities  // granted roles/permissions
                    );

                // Attach request metadata (IP, session) to the authentication
                authentication.setDetails(
                    new WebAuthenticationDetailsSource().buildDetails(request)
                );

                // Step 5: Store in SecurityContext — this is what makes the
                // request "authenticated" for all downstream security checks
                SecurityContextHolder.getContext().setAuthentication(authentication);

                log.debug("Authenticated user '{}' (id={}, role={})", username, userId, role);
            }
        } catch (Exception ex) {
            // Log but don't throw — let the request continue to the filter chain.
            // If authentication wasn't set, Spring Security will reject the request
            // with 401 Unauthorized when the endpoint requires authentication.
            log.error("Cannot set user authentication in SecurityContext: {}", ex.getMessage());
        }

        // Always continue the filter chain — Spring Security handles rejection
        filterChain.doFilter(request, response);
    }

    /**
     * Extract the JWT token from the HTTP Authorization header.
     *
     * Expected header format: "Authorization: Bearer eyJhbGci..."
     *
     * @param request The incoming HTTP request
     * @return The JWT string without the "Bearer " prefix, or null if absent/malformed
     */
    private String extractJwtFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");

        // Validate the header: must exist and start with "Bearer "
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            // Trim "Bearer " prefix (7 characters) to get just the token
            return bearerToken.substring(7);
        }

        return null; // No valid Authorization header found
    }
}
