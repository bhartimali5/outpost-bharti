package com.thub.outpost.founder.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.Role;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * OP-017's required unit test: sign, verify, expiry. No Spring: TokenService is built directly with a fixed clock,
 * so "15 minutes later" is exact.
 */
class TokenServiceTest {

    private static final String SECRET = "unit-test-secret-at-least-32-bytes-long!!";
    private static final Instant NOW = Instant.parse("2026-06-15T10:00:00Z");
    private static final UUID FOUNDER = UUID.randomUUID();

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void aSignedToken_verifiesAndCarriesTheClaims() {
        TokenService tokens = tokenService(SECRET, NOW);

        String token = tokens.issueAccessToken(FOUNDER, Role.ADMIN, "asha@example.com");

        assertThat(tokens.verify(token)).hasValueSatisfying(claims -> {
            assertThat(claims.founderId()).isEqualTo(FOUNDER);
            assertThat(claims.role()).isEqualTo(Role.ADMIN);
            assertThat(claims.email()).isEqualTo("asha@example.com");
        });
    }

    @Test
    void theTokenIsAnHs256JwtWithTheAgreedClaims() throws Exception {
        String token = tokenService(SECRET, NOW).issueAccessToken(FOUNDER, Role.FOUNDER, "asha@example.com");

        String[] parts = token.split("\\.");
        assertThat(parts).hasSize(3); // header.payload.signature
        Map<?, ?> header = decode(parts[0]);
        Map<?, ?> payload = decode(parts[1]);
        assertThat(header.get("alg")).isEqualTo("HS256");
        assertThat(payload.get("sub")).isEqualTo(FOUNDER.toString());
        assertThat(payload.get("role")).isEqualTo("FOUNDER");
        assertThat(payload.get("email")).isEqualTo("asha@example.com");
        assertThat(payload.get("iss")).isEqualTo("outpost");
        // 15 minutes between issued-at and expiry
        assertThat(((Number) payload.get("exp")).longValue() - ((Number) payload.get("iat")).longValue()).isEqualTo(900);
    }

    @Test
    void isValidUntilItsExpiry_andNotOneSecondAfter() {
        String token = tokenService(SECRET, NOW).issueAccessToken(FOUNDER, Role.FOUNDER, "a@example.com");

        assertThat(tokenService(SECRET, NOW.plus(Duration.ofMinutes(15))).verify(token)).isPresent();
        assertThat(tokenService(SECRET, NOW.plus(Duration.ofMinutes(15)).plusSeconds(1)).verify(token)).isEmpty();
    }

    @Test
    void aTokenSignedWithAnotherSecret_isRejected() {
        String forged = tokenService("another-secret-that-is-also-32-bytes-long", NOW)
                .issueAccessToken(FOUNDER, Role.ADMIN, "a@example.com");

        assertThat(tokenService(SECRET, NOW).verify(forged)).isEmpty();
    }

    @Test
    void changingAClaim_breaksTheSignature() throws Exception {
        TokenService tokens = tokenService(SECRET, NOW);
        String[] parts = tokens.issueAccessToken(FOUNDER, Role.FOUNDER, "a@example.com").split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String promoted = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.replace("\"FOUNDER\"", "\"ADMIN\"").getBytes(StandardCharsets.UTF_8));

        // Same header and signature, edited payload: a founder trying to make themselves admin.
        assertThat(tokens.verify(parts[0] + "." + promoted + "." + parts[2])).isEmpty();
    }

    @Test
    void anUnsignedToken_isRejected() {
        String header = base64("{\"alg\":\"none\"}");
        String payload = base64("{\"sub\":\"" + FOUNDER + "\",\"role\":\"ADMIN\",\"iss\":\"outpost\",\"exp\":9999999999}");

        assertThat(tokenService(SECRET, NOW).verify(header + "." + payload + ".")).isEmpty();
    }

    @Test
    void aTokenFromAnotherIssuer_isRejected() {
        JwtProperties otherIssuer = new JwtProperties(SECRET, "someone-else", Duration.ofMinutes(15), Duration.ofDays(30));
        String token = new TokenService(otherIssuer, Clock.fixed(NOW, ZoneOffset.UTC))
                .issueAccessToken(FOUNDER, Role.FOUNDER, "a@example.com");

        assertThat(tokenService(SECRET, NOW).verify(token)).isEmpty();
    }

    @Test
    void garbage_isRejected() {
        TokenService tokens = tokenService(SECRET, NOW);

        assertThat(tokens.verify("not-a-jwt")).isEmpty();
        assertThat(tokens.verify("")).isEmpty();
        assertThat(tokens.verify("a.b.c")).isEmpty();
    }

    @Test
    void aSecretShorterThan32Bytes_stopsTheApplicationFromStarting() {
        JwtProperties weak = new JwtProperties("too-short", "outpost", Duration.ofMinutes(15), Duration.ofDays(30));
        JwtProperties missing = new JwtProperties(null, "outpost", Duration.ofMinutes(15), Duration.ofDays(30));

        assertThatThrownBy(() -> new TokenService(weak, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("at least 32 bytes");
        assertThatThrownBy(() -> new TokenService(missing, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class);
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private static TokenService tokenService(String secret, Instant now) {
        JwtProperties properties = new JwtProperties(secret, "outpost", Duration.ofMinutes(15), Duration.ofDays(30));
        return new TokenService(properties, Clock.fixed(now, ZoneOffset.UTC));
    }

    private Map<?, ?> decode(String part) throws Exception {
        return json.readValue(Base64.getUrlDecoder().decode(part), Map.class);
    }

    private static String base64(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
