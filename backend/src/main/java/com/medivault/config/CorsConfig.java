package com.medivault.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

/**
 * CorsConfig — Cross-Origin Resource Sharing configuration.
 *
 * WHY CORS IS NEEDED (for viva):
 * ─────────────────────────────────────────────────────────────────
 * Browsers enforce the Same-Origin Policy: a web page can only make
 * API requests to the SAME domain it was served from.
 *
 * Our setup:
 *   React frontend: http://localhost:5173 (Vite dev server)
 *   Spring Boot API: http://localhost:8080
 *
 * These are different "origins" (different ports), so the browser
 * would block React's API calls without CORS headers.
 *
 * CORS allows the server to tell the browser: "Requests from
 * http://localhost:5173 are allowed."
 *
 * The browser sends a "preflight" OPTIONS request first; the server
 * responds with CORS headers; then the browser allows the actual request.
 *
 * PRODUCTION NOTE: Restrict allowedOrigins to your actual domain only.
 * ─────────────────────────────────────────────────────────────────
 */
@Configuration
public class CorsConfig {

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();

        // Allow the React development server origin
        // In production: replace with actual frontend domain
        config.setAllowedOrigins(List.of(
            "http://localhost:5173",  // Vite dev server (default)
            "http://localhost:5174",  // Vite dev server (alternate port)
            "http://localhost:5175",  // Vite dev server (alternate port)
            "http://localhost:3000"   // CRA / alternative dev server
        ));

        // Allow standard HTTP methods used by our REST API
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));

        // Allow the Authorization header (for JWT Bearer tokens)
        // and Content-Type header (for JSON bodies)
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));

        // Allow the browser to expose the Authorization header in responses
        config.setExposedHeaders(List.of("Authorization", "Content-Disposition"));

        // Allow cookies (not used here, but good practice to enable)
        config.setAllowCredentials(true);

        // Cache preflight response for 1 hour (reduces preflight overhead)
        config.setMaxAge(3600L);

        // Apply this CORS configuration to all endpoints
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);

        return new CorsFilter(source);
    }
}
