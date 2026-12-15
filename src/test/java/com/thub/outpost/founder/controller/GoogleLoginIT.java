package com.thub.outpost.founder.controller;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.OAuthLoginSuccessHandler;
import com.thub.outpost.founder.security.OpaqueTokens;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FakeOAuthLogins;
import com.thub.outpost.support.TestDataCleaner;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Google sign-in (OP-020) against a real Postgres, without Google.
 *
 * The real flow has three parts:
 * <ol>
 *   <li>Browser to Google: GET /oauth2/authorization/google redirects to Google. Tested through the real filter
 *       chain below (no network: we only look at the redirect).</li>
 *   <li>Google back to us: Spring exchanges the code with Google, checks the ID token and reads the user info.
 *       That needs Google, so it is the one step replaced: a fake signed-in Google user (FakeOAuthLogins) is handed
 *       to the real success handler bean, exactly as Spring would hand over the real one.</li>
 *   <li>Frontend to us: POST /api/v1/auth/oauth/exchange with the code, then the tokens work on /me. Real.</li>
 * </ol>
 */
class GoogleLoginIT extends AbstractIntegrationTest {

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
    OAuthLoginSuccessHandler successHandler;

    @BeforeEach
    void cleanTables() {
        cleaner.clean("founder"); // CASCADE: identities and every token table
    }

    // ---- step 1: the redirect to Google ----------------------------------------------------------

    @Test
    void startingSignIn_redirectsToGoogle_withOurClientIdAndTheOpenidEmailProfileScope() throws Exception {
        String location = mockMvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();

        Map<String, String> query = UriComponentsBuilder.fromUriString(location).build().getQueryParams().toSingleValueMap();
        assertThat(location).startsWith("https://accounts.google.com/o/oauth2/v2/auth?");
        assertThat(query).containsEntry("client_id", "test-google-client-id")
                .containsEntry("response_type", "code")
                .containsEntry("redirect_uri", "http://localhost/login/oauth2/code/google")
                .containsKeys("state", "nonce"); // state: anti-CSRF; nonce: ties the ID token to this sign-in
        assertThat(java.net.URLDecoder.decode(query.get("scope"), java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("openid email profile");
    }

    @Test
    void aCallbackThatGoogleDidNotStart_goesBackToTheFrontendWithAnError() throws Exception {
        // No sign-in was started in this browser, so Spring rejects it (this is what blocks forged callbacks).
        mockMvc.perform(get("/login/oauth2/code/google").param("code", "forged").param("state", "forged"))
                .andExpect(status().is3xxRedirection())
                .andExpect(result -> assertThat(result.getResponse().getRedirectedUrl())
                        .isEqualTo("http://localhost:3000/oauth/callback?error=OAUTH_FAILED"));
    }

    @Test
    void apiCallsWithoutAToken_stillGet401_notARedirectToGoogle() throws Exception {
        mockMvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }

    // ---- steps 2 and 3: success handler, code exchange, tokens ------------------------------------

    @Test
    void aNewGoogleUser_getsAVerifiedNotOnboardedAccount_andTheUsualTokens() throws Exception {
        String code = signInWithGoogle("google-sub-1", "Asha@Gmail.com", true, "Asha Rao");

        JsonNode tokens = body(exchange(code).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").isNotEmpty()));

        me(tokens).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("asha@gmail.com"))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.onboarded").value(false))
                .andExpect(jsonPath("$.founderName").value("Asha Rao"))
                .andExpect(jsonPath("$.role").value("FOUNDER"));
        assertThat(jdbc.queryForMap("SELECT provider, provider_subject FROM founder_identity"))
                .containsEntry("provider", "GOOGLE").containsEntry("provider_subject", "google-sub-1");
        assertThat(jdbc.queryForObject("SELECT password_hash IS NULL FROM founder", Boolean.class)).isTrue();
    }

    @Test
    void theSameGoogleUserAgain_signsIntoTheSameAccount() throws Exception {
        String first = me(body(exchange(signInWithGoogle("google-sub-1", "asha@gmail.com", true, "Asha Rao"))))
                .andReturn().getResponse().getContentAsString();
        String second = me(body(exchange(signInWithGoogle("google-sub-1", "asha@gmail.com", true, "Asha Rao"))))
                .andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(second).get("id")).isEqualTo(json.readTree(first).get("id"));
        assertThat(founders.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM founder_identity", Integer.class)).isEqualTo(1);
    }

    @Test
    void theRefreshTokenFromGoogleSignIn_worksLikeAnyOther() throws Exception {
        JsonNode tokens = body(exchange(signInWithGoogle("google-sub-1", "asha@gmail.com", true, "Asha Rao")));

        mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", tokens.get("refreshToken").asText()))))
                .andExpect(status().isOk());
    }

    @Test
    void aGoogleAccountWithoutAVerifiedEmail_isRefused_andNoAccountIsCreated() throws Exception {
        String location = callSuccessHandler(FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", false, "Asha"));

        assertThat(location).isEqualTo("http://localhost:3000/oauth/callback?error=PROVIDER_EMAIL_NOT_VERIFIED");
        assertThat(founders.count()).isZero();
    }

    @Test
    void aGoogleEmailAlreadyUsedByAnEmailAccount_isRefused_untilAccountLinkingInOp022() throws Exception {
        founders.save(aFounder().withEmail("asha@gmail.com").verified()
                .withIdentity(IdentityProvider.EMAIL, "asha@gmail.com").build());

        String location = callSuccessHandler(FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha"));

        assertThat(location).isEqualTo("http://localhost:3000/oauth/callback?error=EMAIL_TAKEN");
        assertThat(founders.count()).isEqualTo(1);
    }

    // ---- the one-time login code -----------------------------------------------------------------

    @Test
    void aLoginCodeWorksOnlyOnce() throws Exception {
        String code = signInWithGoogle("google-sub-1", "asha@gmail.com", true, "Asha");
        exchange(code).andExpect(status().isOk());

        exchange(code).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_LOGIN_CODE"));
    }

    @Test
    void anExpiredLoginCode_isRejected() throws Exception {
        String code = signInWithGoogle("google-sub-1", "asha@gmail.com", true, "Asha");
        jdbc.update("UPDATE oauth_login_code SET expires_at = now() - interval '1 second'");

        exchange(code).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_LOGIN_CODE"));
    }

    @Test
    void anUnknownCode_is401_andABlankOne_is400() throws Exception {
        exchange("made-up").andExpect(status().isUnauthorized());
        exchange(" ").andExpect(status().isBadRequest());
    }

    @Test
    void theLoginCodeIsStoredOnlyAsAHash_validForOneMinute() throws Exception {
        String code = signInWithGoogle("google-sub-1", "asha@gmail.com", true, "Asha");

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT token_hash, EXTRACT(EPOCH FROM expires_at - created_at) AS ttl_seconds FROM oauth_login_code");
        assertThat(row.get("token_hash")).isEqualTo(OpaqueTokens.sha256Hex(code)).isNotEqualTo(code);
        assertThat(((Number) row.get("ttl_seconds")).doubleValue())
                .isCloseTo(60, org.assertj.core.data.Offset.offset(5.0));
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /** Steps 1+2: a completed Google sign-in reaches our success handler. Returns the code from the redirect. */
    private String signInWithGoogle(String sub, String email, boolean verified, String name) throws Exception {
        String location = callSuccessHandler(FakeOAuthLogins.google(sub, email, verified, name));
        String code = UriComponentsBuilder.fromUri(URI.create(location)).build().getQueryParams().getFirst("code");
        assertThat(code).as("redirect: " + location).isNotBlank();
        return code;
    }

    private String callSuccessHandler(OAuth2AuthenticationToken login) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(new MockHttpServletRequest(), response, login);
        assertThat(response.getRedirectedUrl()).startsWith("http://localhost:3000/oauth/callback?");
        return response.getRedirectedUrl();
    }

    private ResultActions exchange(String code) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/oauth/exchange").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("code", code))));
    }

    private ResultActions me(JsonNode tokens) throws Exception {
        return mockMvc.perform(get("/api/v1/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get("accessToken").asText()));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
