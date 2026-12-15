package com.thub.outpost.founder.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.security.jwt.* from application.yml, bound to a typed object.
 * "15m" and "30d" in the YAML become Durations automatically.
 *
 * @param secret          HS256 signing key; at least 32 bytes (checked at startup by TokenService)
 * @param issuer          the "iss" claim put in, and required from, every access token
 * @param accessTokenTtl  how long an access token is valid
 * @param refreshTokenTtl how long a refresh token is valid
 */
@ConfigurationProperties("outpost.security.jwt")
public record JwtProperties(String secret, String issuer, Duration accessTokenTtl, Duration refreshTokenTtl) {
}
