package com.medivault.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** JwtResponse DTO — returned to the client after successful login. */
@Data
@AllArgsConstructor
public class JwtResponse {
    private String token;
    private String tokenType = "Bearer";
    private Long userId;
    private String username;
    private String fullName;
    private String role;

    public JwtResponse(String token, Long userId, String username, String fullName, String role) {
        this.token = token;
        this.userId = userId;
        this.username = username;
        this.fullName = fullName;
        this.role = role;
    }
}
