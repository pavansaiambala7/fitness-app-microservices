package com.fitness.userservice.auth;

import com.fitness.userservice.dto.Responses.UserResponse;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Request and response records of {@code /api/auth}. */
public final class AuthDtos {

    private AuthDtos() {
    }

    /**
     * The 72 in {@code @Size} is not arbitrary: BCrypt only uses the first 72 bytes of a password
     * and silently ignores the rest, so a longer limit would let two different passwords match.
     */
    public record RegisterRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be a valid address")
            @Size(max = 255, message = "Email must be at most 255 characters") String email,
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters")
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).*$", message = "Password must contain a letter and a digit")
            String password,
            @Size(max = 100, message = "First name must be at most 100 characters") String firstName,
            @Size(max = 100, message = "Last name must be at most 100 characters") String lastName) {

        /** Never print the password, not even in a log line or an exception message. */
        @Override
        public String toString() {
            return "RegisterRequest[email=" + email + ", password=***]";
        }
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required") String email,
            @NotBlank(message = "Password is required") String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + ", password=***]";
        }
    }

    /** The token goes in {@code Authorization: Bearer <token>} on every later request. */
    public record AuthResponse(String token, String tokenType, Instant expiresAt, UserResponse user) {

        public static AuthResponse bearer(String token, Instant expiresAt, UserResponse user) {
            return new AuthResponse(token, "Bearer", expiresAt, user);
        }
    }
}
