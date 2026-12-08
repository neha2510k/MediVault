package com.medivault.dto;

import com.medivault.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * RegisterRequest DTO — data transfer object for the registration endpoint.
 *
 * DTOs (Data Transfer Objects) decouple the API contract from the internal entity model.
 * We validate here using Bean Validation annotations before touching the service layer.
 */
@Data
public class RegisterRequest {

    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 50, message = "Username must be 3-50 characters")
    private String username;

    @NotBlank(message = "Password is required")
    @Size(min = 6, message = "Password must be at least 6 characters")
    private String password;

    @Email(message = "Invalid email format")
    private String email;

    @NotBlank(message = "Full name is required")
    @Size(max = 100)
    private String fullName;

    @NotNull(message = "Role is required")
    private User.Role role;

    /** Optional: only required if role is DOCTOR */
    private String specialty;
}
