package com.fitness.userservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterRequest {
    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    /**
     * Optional. Users provisioned from Keycloak have no local password —
     * Keycloak owns their credentials.
     */
    @Size(min = 8, message = "Password must have at least 8 characters")
    private String password;

    private String keycloakId;

    private String firstName;
    private String lastName;
}
