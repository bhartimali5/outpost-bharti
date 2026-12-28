package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/auth/login. No password-policy checks here: login only compares against what was stored. */
public record LoginRequest(@NotBlank String email, @NotBlank String password) {
}
