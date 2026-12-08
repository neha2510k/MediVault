package com.medivault.config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * JwtTokenProvider — creates and validates JSON Web Tokens (JWTs).
 *
 * HOW JWTs WORK (for viva explanation):
 * ─────────────────────────────────────────────────────────────────
 * A JWT has three Base64URL-encoded parts separated by dots:
 *   Header.Payload.Signature
 *
 * Header: { "alg": "HS256", "typ": "JWT" }
 * Payload: { "sub": "userId", "role": "PATIENT", "iat": ..., "exp": ... }
 * Signature: HMAC-SHA256(base64(header) + "." + base64(payload), secretKey)
 *
 * The signature ensures the token hasn't been tampered with.
 * If anyone modifies the payload (e.g., changes role to HOSPITAL_ADMIN),
 * the signature check fails → request rejected.
 *
 * JWTs are STATELESS — the server doesn't store them. Every request
 * includes the token in the Authorization header; the server just verifies
 * the signature and reads the claims.
 *
 * ALGORITHM: HS256 (HMAC with SHA-256)
 *   - Symmetric: same key for signing and verification (server-side only)
 *   - For production with microservices: consider RS256 (asymmetric RSA)
 * ─────────────────────────────────────────────────────────────────
 */
@Slf4j
@Component
public class JwtTokenProvider {

    /**
     * Secret key from application.properties.
     * Must be at least 256 bits for HS256 (32 characters minimum).
     * Stored as Base64-encoded string in config.
     */
    @Value("${jwt.secret}")
    private String jwtSecret;

    /**
     * Token validity period in milliseconds.
     * Default: 86400000 ms = 24 hours.
     */
    @Value("${jwt.expiration}")
    private long jwtExpiration;

    /**
     * Lazily-initialized SecretKey derived from the Base64-encoded secret.
     * Using @Lazy pattern to avoid initialization order issues.
     */
    private SecretKey secretKey;

    /**
     * Derive the javax.crypto.SecretKey from the Base64 string in config.
     * Keys.hmacShaKeyFor() validates the key length for HS256.
     */
    private SecretKey getSigningKey() {
        if (secretKey == null) {
            byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
            secretKey = Keys.hmacShaKeyFor(keyBytes);
        }
        return secretKey;
    }

    /**
     * Generate a JWT token for a successfully authenticated user.
     *
     * Token payload (claims):
     *   - sub: userId (as string) — the "subject" of the token
     *   - role: user's role (PATIENT / DOCTOR / HOSPITAL_ADMIN)
     *   - username: for display purposes
     *   - iat: issued-at timestamp
     *   - exp: expiry timestamp (iat + jwtExpiration)
     *
     * @param userId   Database ID of the user
     * @param username The user's login username
     * @param role     The user's role enum value
     * @return Signed JWT string to return to the client
     */
    public String generateToken(Long userId, String username, String role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + jwtExpiration);

        return Jwts.builder()
            .subject(String.valueOf(userId))           // Standard "sub" claim
            .claim("role", role)                       // Custom role claim
            .claim("username", username)               // Custom username claim
            .issuedAt(now)                             // "iat" claim
            .expiration(expiry)                        // "exp" claim
            .signWith(getSigningKey())                 // Sign with HS256
            .compact();                                // Build the JWT string
    }

    /**
     * Extract the user ID from a JWT token.
     * Throws JwtException if the token is invalid or expired.
     *
     * @param token JWT string from Authorization header
     * @return userId as Long
     */
    public Long getUserIdFromToken(String token) {
        Claims claims = parseClaims(token);
        return Long.parseLong(claims.getSubject());
    }

    /**
     * Extract the username from a JWT token.
     */
    public String getUsernameFromToken(String token) {
        Claims claims = parseClaims(token);
        return claims.get("username", String.class);
    }

    /**
     * Extract the role from a JWT token.
     */
    public String getRoleFromToken(String token) {
        Claims claims = parseClaims(token);
        return claims.get("role", String.class);
    }

    /**
     * Validate a JWT token — checks signature and expiry.
     *
     * @param token JWT string to validate
     * @return true if valid; false if invalid/expired/malformed
     */
    public boolean validateToken(String token) {
        try {
            parseClaims(token); // Throws if invalid
            return true;
        } catch (ExpiredJwtException ex) {
            log.warn("JWT token expired: {}", ex.getMessage());
        } catch (UnsupportedJwtException ex) {
            log.warn("JWT token unsupported: {}", ex.getMessage());
        } catch (MalformedJwtException ex) {
            log.warn("JWT token malformed: {}", ex.getMessage());
        } catch (SecurityException ex) {
            log.warn("JWT signature invalid: {}", ex.getMessage());
        } catch (IllegalArgumentException ex) {
            log.warn("JWT claims string empty: {}", ex.getMessage());
        }
        return false;
    }

    /**
     * Parse and verify the JWT, returning the Claims (payload).
     * This is the core verification step — jjwt re-computes the signature
     * and compares it to the stored signature in the token.
     */
    private Claims parseClaims(String token) {
        return Jwts.parser()
            .verifyWith(getSigningKey())   // Verify signature
            .build()
            .parseSignedClaims(token)      // Parse and validate
            .getPayload();                 // Get claims body
    }
}
