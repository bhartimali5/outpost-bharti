package com.thub.outpost.founder.controller;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.JwtProperties;
import com.thub.outpost.founder.security.TokenService;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FakeEmailSender;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * OP-017 end to end through the real security filter chain and a real Postgres: sign-up, login, /me, the token
 * checks, and CORS. (Refresh-token rotation is in RefreshTokenIT; email verification in EmailVerificationIT.)
 *
 * The round trip verifies the email for real, with the token from the email. The other tests mark the email
 * verified directly in the database, because verification is not what they are about.
 */
class AuthFlowIT extends AbstractIntegrationTest {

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
    TokenService tokens;
    @Autowired
    JwtProperties jwtProperties;
    @Autowired
    TestAuth auth;
    @Autowired
    FakeEmailSender mail;

    @BeforeEach
    void cleanTables() {
        cleaner.clean("founder"); // CASCADE: founder_identity, refresh_token and verification_token too
        mail.clear();
    }

    // ---- sign-up ---------------------------------------------------------------------------------

    @Test
    void signup_returns201_andCreatesAnUnverifiedFounderWithABcryptHashAndAnEmailIdentity() throws Exception {
        signup("Asha@Example.com", PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.email").value("asha@example.com"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.onboarded").value(false))
                .andExpect(jsonPath("$.role").value("FOUNDER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString(PASSWORD))))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("$2a$"))));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT password_hash, email_verified, onboarded, role FROM founder WHERE email = 'asha@example.com'");
        assertThat((String) row.get("password_hash")).startsWith("$2a$10$"); // BCrypt, strength 10
        assertThat(row).containsEntry("email_verified", false).containsEntry("onboarded", false)
                .containsEntry("role", "FOUNDER");
        assertThat(jdbc.queryForMap("SELECT provider, provider_subject FROM founder_identity"))
                .containsEntry("provider", "EMAIL").containsEntry("provider_subject", "asha@example.com");
    }

    @Test
    void signup_withAnExistingEmail_is409EmailTaken_evenInADifferentCase() throws Exception {
        signup("asha@example.com", PASSWORD).andExpect(status().isCreated());

        signup("ASHA@example.com", "another password!").andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

    @Test
    void signup_withAPasswordShorterThan10Characters_is400() throws Exception {
        signup("asha@example.com", "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'password')]").isNotEmpty());
    }

    @Test
    void signup_withAnInvalidEmail_is400() throws Exception {
        signup("not-an-email", PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')]").isNotEmpty());
    }

    @Test
    void signup_withAPasswordOver72Bytes_is400() throws Exception {
        signup("asha@example.com", "x".repeat(73)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'password')]").isNotEmpty());
    }

    // ---- login -----------------------------------------------------------------------------------

    @Test
    void signup_verify_login_me_roundTrip() throws Exception {
        signup("asha@example.com", PASSWORD).andExpect(status().isCreated());
        String token = mail.sentTo("asha@example.com").get(0).token();
        mockMvc.perform(post("/api/v1/auth/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("token", token))))
                .andExpect(status().isNoContent());

        JsonNode tokensJson = body(login("asha@example.com", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(1800)));

        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(tokensJson.get("accessToken"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("asha@example.com"))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.onboarded").value(false))
                .andExpect(jsonPath("$.role").value("FOUNDER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void theAccessTokenCarriesTheFounderIdRoleAndEmail() throws Exception {
        signup("asha@example.com", PASSWORD);
        markVerified("asha@example.com");
        String accessToken = body(login("asha@example.com", PASSWORD)).get("accessToken").asText();
        UUID founderId = founders.findByEmail("asha@example.com").orElseThrow().getId();

        assertThat(tokens.verify(accessToken)).hasValueSatisfying(claims -> {
            assertThat(claims.founderId()).isEqualTo(founderId);
            assertThat(claims.role().name()).isEqualTo("FOUNDER");
            assertThat(claims.email()).isEqualTo("asha@example.com");
        });
    }

    @Test
    void login_beforeTheEmailIsVerified_is403EmailNotVerified() throws Exception {
        signup("asha@example.com", PASSWORD);

        login("asha@example.com", PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
    }

    @Test
    void wrongPassword_andUnknownEmail_getTheSame401() throws Exception {
        signup("asha@example.com", PASSWORD);
        markVerified("asha@example.com");

        JsonNode wrongPassword = body(login("asha@example.com", "wrong password!!").andExpect(status().isUnauthorized()));
        JsonNode unknownEmail = body(login("nobody@example.com", PASSWORD).andExpect(status().isUnauthorized()));

        assertThat(wrongPassword.get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
        // Nothing in the answer tells the two cases apart.
        assertThat(unknownEmail.get("code")).isEqualTo(wrongPassword.get("code"));
        assertThat(unknownEmail.get("detail")).isEqualTo(wrongPassword.get("detail"));
        assertThat(unknownEmail.get("title")).isEqualTo(wrongPassword.get("title"));
    }

    @Test
    void wrongPassword_onAnUnverifiedAccount_is401_not403() throws Exception {
        signup("asha@example.com", PASSWORD);

        login("asha@example.com", "wrong password!!").andExpect(status().isUnauthorized());
    }

    @Test
    void login_stillWorks_whenTheRequestCarriesAStaleToken() throws Exception {
        signup("asha@example.com", PASSWORD);
        markVerified("asha@example.com");

        mockMvc.perform(post("/api/v1/auth/login").header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.garbage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "asha@example.com", "password", PASSWORD))))
                .andExpect(status().isOk());
    }

    // ---- /me and the token checks ----------------------------------------------------------------

    @Test
    void me_withoutAToken_is401ProblemDetail_withWwwAuthenticate() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.instance").value("/api/v1/me"));
    }

    @Test
    void me_withAnExpiredToken_is401() throws Exception {
        Founder founder = founders.save(aFounder().verified().build());
        // Issued an hour ago, so it expired 45 minutes ago.
        TokenService anHourAgo = new TokenService(jwtProperties,
                Clock.fixed(Instant.now().minus(Duration.ofHours(1)), ZoneOffset.UTC));
        String expired = anHourAgo.issueAccessToken(founder.getId(), founder.getRole(), founder.getEmail());

        me("Bearer " + expired).andExpect(status().isUnauthorized());
    }

    @Test
    void me_withATamperedToken_is401() throws Exception {
        String[] parts = auth.newFounderBearer().substring("Bearer ".length()).split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String edited = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.replace("\"FOUNDER\"", "\"ADMIN\"").getBytes(StandardCharsets.UTF_8));

        me("Bearer " + parts[0] + "." + edited + "." + parts[2]).andExpect(status().isUnauthorized());
    }

    @Test
    void me_withATokenForAFounderWhoNoLongerExists_is401() throws Exception {
        Founder founder = founders.save(aFounder().verified().build());
        String bearer = auth.bearerFor(founder);
        founders.deleteById(founder.getId());

        me(bearer).andExpect(status().isUnauthorized());
    }

    @Test
    void me_withGarbageOrTheWrongScheme_is401() throws Exception {
        me("Bearer not-a-token").andExpect(status().isUnauthorized());
        me("Basic YXNoYTpwYXNzd29yZA==").andExpect(status().isUnauthorized());
        me("Bearer ").andExpect(status().isUnauthorized());
    }

    @Test
    void me_takesTheRoleFromTheDatabase_notFromTheToken() throws Exception {
        Founder founder = founders.save(aFounder().admin().verified().build());
        String bearer = auth.bearerFor(founder); // the token says ADMIN
        jdbc.update("UPDATE founder SET role = 'FOUNDER' WHERE id = ?", founder.getId()); // demoted since

        me(bearer).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("FOUNDER"));
    }

    // ---- public endpoints and CORS ---------------------------------------------------------------

    @Test
    void healthAndApiDocs_arePublic() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void corsPreflight_fromTheConfiguredOrigin_isAllowed() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));
    }

    @Test
    void corsPreflight_fromAnyOtherOrigin_isRejected() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private ResultActions signup(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private ResultActions me(String authorization) throws Exception {
        return mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, authorization));
    }

    /** Shortcut for tests that are not about verification (EmailVerificationIT covers the real flow). */
    private void markVerified(String email) {
        jdbc.update("UPDATE founder SET email_verified = true WHERE email = ?", email);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String bearer(JsonNode token) {
        return "Bearer " + token.asText();
    }
}
