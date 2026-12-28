package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/v1/auth/signup. The password is the plain text the user typed; it is hashed with BCrypt straight away
 * and never stored or logged. (A plain "password" field is fine in a REQUEST; a hash must never be in any DTO.)
 *
 * Password policy: at least 10 characters (the story's rule). BCrypt only uses the first 72 bytes, so AuthService
 * also rejects longer passwords instead of silently ignoring the rest.
 */
public record SignupRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @NotNull @Size(min = 10, message = "must be at least 10 characters") String password) {
}
