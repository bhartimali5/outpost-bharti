package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/auth/refresh: trade a refresh token for a new token pair. */
public record RefreshRequest(@NotBlank String refreshToken) {
}
