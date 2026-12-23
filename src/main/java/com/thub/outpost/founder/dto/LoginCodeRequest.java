package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/auth/oauth/exchange: the one-time code from the redirect after Google/LinkedIn sign-in. */
public record LoginCodeRequest(@NotBlank String code) {
}
