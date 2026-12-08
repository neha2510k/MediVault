package com.medivault.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** LoginRequest DTO — username and password for authentication. */
@Data
public class LoginRequest {

    @NotBlank(message = "Username is required")
    private String username;

    @NotBlank(message = "Password is required")
    private String password;
}
