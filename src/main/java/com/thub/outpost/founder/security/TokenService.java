package com.thub.outpost.founder.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.thub.outpost.founder.entity.Role;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * Signs and verifies access tokens: JWTs signed with HS256 (HMAC-SHA256 and one shared secret).
 *
 * A JWT is three base64url parts joined by dots: header.payload.signature. The payload (claims) is only encoded,
 * NOT encrypted: anyone can read it. What makes it trustworthy is the signature: changing a single claim (say, the
 * role) invalidates it, and only someone with the secret can make a new one. So the secret must be long and random.
 *
 * Uses Spring Security's JwtEncoder/JwtDecoder (Nimbus underneath), already on the classpath via the OAuth2 client
 * starter, so no extra JWT library is needed.
 *
 * Claims: iss = outpost, sub = founder id, role, email, iat, exp (outpost.security.jwt.access-token-ttl after iat, 30 minutes).
 * verify() checks the signature, the algorithm (HS256 only), the issuer and the expiry, using the injected Clock.
 */
@Component
public class TokenService {

    /** HS256 uses a 256-bit key; a shorter secret weakens the signature (RFC 7518 section 3.2). */
    static final int MIN_SECRET_BYTES = 32;

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final JwtProperties properties;
    private final Clock clock;

    public TokenService(JwtProperties properties, Clock clock) {
        byte[] secret = properties.secret() == null ? new byte[0] : properties.secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < MIN_SECRET_BYTES) {
            // Fails at startup, so a missing or weak OUTPOST_JWT_SECRET cannot go unnoticed.
            throw new IllegalStateException("outpost.security.jwt.secret (env OUTPOST_JWT_SECRET) must be at least "
                    + MIN_SECRET_BYTES + " bytes; it is " + secret.length);
        }
        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));

        NimbusJwtDecoder nimbusDecoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        // Zero clock skew: issuer and verifier are the same service with the same clock, so the token lifetime is exact.
        JwtTimestampValidator expiry = new JwtTimestampValidator(Duration.ZERO);
        expiry.setClock(clock);
        JwtClaimValidator<Object> issuer = new JwtClaimValidator<>(JwtClaimNames.ISS,
                iss -> properties.issuer().equals(String.valueOf(iss)));
        nimbusDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(expiry, issuer));
        this.decoder = nimbusDecoder;
        this.properties = properties;
        this.clock = clock;
    }

    public String issueAccessToken(UUID founderId, Role role, String email) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(founderId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim("role", role.name())
                .claim("email", email)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * The token's claims if it is genuine and still valid; empty for anything else (bad signature, wrong algorithm,
     * expired, wrong issuer, malformed). Callers never learn which, and do not need to.
     */
    public Optional<AccessTokenClaims> verify(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            return Optional.of(new AccessTokenClaims(
                    UUID.fromString(jwt.getSubject()),
                    Role.valueOf(jwt.getClaimAsString("role")),
                    jwt.getClaimAsString("email")));
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            // JwtException: signature/expiry/format problems. The others: a validly signed token whose claims are
            // not ours (sub not a UUID, unknown or missing role). Treat all of them as "not a valid token".
            return Optional.empty();
        }
    }

    public Duration accessTokenTtl() {
        return properties.accessTokenTtl();
    }

    /** What a valid access token says. The server re-reads role and email from the database on each request. */
    public record AccessTokenClaims(UUID founderId, Role role, String email) {
    }
}
