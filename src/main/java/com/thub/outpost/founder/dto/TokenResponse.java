package com.thub.outpost.founder.dto;

/**
 * The result of login and refresh.
 *
 * @param accessToken  JWT to send as "Authorization: Bearer ..." on every API call
 * @param refreshToken one-time token for POST /api/v1/auth/refresh; keep it secret
 * @param expiresIn    seconds until the access token expires (1800 = 30 minutes)
 */
public record TokenResponse(String accessToken, String refreshToken, long expiresIn) {
}
