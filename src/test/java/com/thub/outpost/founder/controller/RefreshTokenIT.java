package com.thub.outpost.founder.controller;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Refresh tokens against a real Postgres: rotation, reuse detection, expiry, and hashed storage. */
class RefreshTokenIT extends AbstractIntegrationTest {

    private static final String EMAIL = "asha@example.com";
    private static final String PASSWORD = "correct horse battery";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    FounderRepository founders;
    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void createAVerifiedFounder() {
        cleaner.clean("founder");
        founders.save(aFounder().withEmail(EMAIL).verified().withPasswordHash(passwordEncoder.encode(PASSWORD)).build());
    }

    @Test
    void refresh_returnsANewPair_thatWorks() throws Exception {
        JsonNode first = login();

        JsonNode second = body(refresh(first.get("refreshToken").asText())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(1800)));

        assertThat(second.get("refreshToken").asText()).isNotEqualTo(first.get("refreshToken").asText());
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + second.get("accessToken").asText()))
                .andExpect(status().isOk());
    }

    @Test
    void refresh_rotates_theOldRefreshTokenIsRejected() throws Exception {
        String old = login().get("refreshToken").asText();
        refresh(old).andExpect(status().isOk());

        refresh(old).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void reusingAnOldRefreshToken_revokesTheNewOneToo() throws Exception {
        String old = login().get("refreshToken").asText();
        String current = body(refresh(old)).get("refreshToken").asText();

        refresh(old).andExpect(status().isUnauthorized()); // reuse: maybe stolen

        // The revocation was saved despite the 401 (noRollbackFor), so the current token is dead as well.
        refresh(current).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_token WHERE revoked_at IS NULL", Integer.class))
                .isZero();
    }

    @Test
    void reuseDetection_doesNotTouchOtherFounders() throws Exception {
        founders.save(aFounder().withEmail("ravi@example.com").verified()
                .withPasswordHash(passwordEncoder.encode(PASSWORD)).build());
        String ravisToken = body(login("ravi@example.com")).get("refreshToken").asText();
        String old = login().get("refreshToken").asText();
        refresh(old);

        refresh(old).andExpect(status().isUnauthorized());

        refresh(ravisToken).andExpect(status().isOk());
    }

    @Test
    void anExpiredRefreshToken_isRejected() throws Exception {
        String token = login().get("refreshToken").asText();
        jdbc.update("UPDATE refresh_token SET expires_at = now() - interval '1 minute'");

        refresh(token).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void anUnknownRefreshToken_isRejected() throws Exception {
        refresh("made-up-token").andExpect(status().isUnauthorized());
    }

    @Test
    void aBlankRefreshToken_is400() throws Exception {
        refresh(" ").andExpect(status().isBadRequest());
    }

    @Test
    void refreshTokensAreStoredOnlyAsASha256Hash_validFor30Days() throws Exception {
        String raw = login().get("refreshToken").asText();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT token_hash, EXTRACT(EPOCH FROM expires_at - created_at) AS ttl_seconds FROM refresh_token");
        assertThat(row.get("token_hash")).isEqualTo(sha256(raw)).isNotEqualTo(raw);
        // created_at is stamped by the auditing listener a moment after expires_at was computed, so allow a little.
        assertThat(((Number) row.get("ttl_seconds")).doubleValue())
                .isCloseTo(30 * 24 * 3600, org.assertj.core.data.Offset.offset(5.0));
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private JsonNode login() throws Exception {
        return body(login(EMAIL));
    }

    private ResultActions login(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk());
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("refreshToken", refreshToken))));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
