package com.thub.outpost.founder.controller;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.OAuthLoginSuccessHandler;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FakeEmailSender;
import com.thub.outpost.support.FakeOAuthLogins;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.net.URI;
import java.util.List;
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
 * OP-022, "one account per founder", against a real Postgres. The three scenarios from the story:
 * email then Google (linked: one founder, two identities); an unverified email then Google (refused, the
 * pre-hijacking attack); and Google then email sign-up (409 with a hint).
 *
 * Google sign-in is the fake from FakeOAuthLogins handed to the real success handler, as in GoogleLoginIT.
 */
class AccountLinkingIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String CALLBACK = "http://localhost:3000/oauth/callback";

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
    @Autowired
    FakeEmailSender mail;
    @Autowired
    TestAuth auth;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder");
        mail.clear();
    }

    // ---- 1. email account first, then Google: linked --------------------------------------------

    @Test
    void signupAndVerifyByEmail_thenGoogleWithTheSameEmail_isOneFounderWithTwoIdentities() throws Exception {
        signup("asha@gmail.com").andExpect(status().isCreated());
        verify(mail.sentTo("asha@gmail.com").get(0).token());
        String founderId = onlyFounderId();

        JsonNode tokens = body(exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk()));

        assertThat(founders.count()).isEqualTo(1);
        assertThat(onlyFounderId()).isEqualTo(founderId);
        assertThat(jdbc.queryForList("SELECT provider FROM founder_identity ORDER BY provider", String.class))
                .containsExactly("EMAIL", "GOOGLE");
        // The Google sign-in logs into the very same account, with the same data.
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(founderId));
    }

    @Test
    void afterLinking_bothWaysOfSigningInReachTheSameAccount() throws Exception {
        signup("asha@gmail.com");
        verify(mail.sentTo("asha@gmail.com").get(0).token());
        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());

        JsonNode byPassword = body(login("asha@gmail.com", PASSWORD).andExpect(status().isOk()));
        JsonNode byGoogle = body(exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk()));

        String viaPassword = idFromMe(byPassword);
        assertThat(idFromMe(byGoogle)).isEqualTo(viaPassword);
        assertThat(founders.count()).isEqualTo(1);
    }

    @Test
    void aSecondGoogleSignIn_reusesTheLink_insteadOfAddingAnother() throws Exception {
        founders.save(aFounder().withEmail("asha@gmail.com").verified().withIdentity(IdentityProvider.EMAIL, "asha@gmail.com").build());

        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());
        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM founder_identity", Integer.class)).isEqualTo(2);
    }

    @Test
    void theGoogleEmailMatchesIgnoringCase() throws Exception {
        founders.save(aFounder().withEmail("asha@gmail.com").verified().build());

        exchange(googleSignIn("google-sub-1", "Asha@GMAIL.com")).andExpect(status().isOk());

        assertThat(founders.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM founder_identity WHERE provider = 'GOOGLE'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void linking_doesNotChangeThePasswordOrTheProfile() throws Exception {
        founders.save(aFounder().withEmail("asha@gmail.com").verified().withPasswordHash("$2a$10$existinghash").build());

        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT password_hash FROM founder", String.class)).isEqualTo("$2a$10$existinghash");
        assertThat(jdbc.queryForObject("SELECT founder_name IS NULL FROM founder", Boolean.class)).isTrue(); // not overwritten by Google's name
    }

    // ---- 2. an unverified email account, then Google: refused -----------------------------------

    @Test
    void anUnverifiedEmailAccount_isNeverLinked_403EmailUnverifiedLink() throws Exception {
        // The pre-hijacking attack: someone signs up with the victim's address. They cannot verify it.
        signup("victim@gmail.com").andExpect(status().isCreated());

        String location = callSuccessHandler(FakeOAuthLogins.google("google-sub-victim", "victim@gmail.com", true, "Victim"));

        assertThat(location).isEqualTo(CALLBACK + "?error=EMAIL_UNVERIFIED_LINK");
        assertThat(founders.count()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT provider FROM founder_identity", String.class)).containsExactly("EMAIL");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM oauth_login_code", Integer.class)).isZero();
    }

    @Test
    void onceTheEmailIsVerified_thatSameGoogleSignIn_isLinked() throws Exception {
        signup("asha@gmail.com");
        assertThat(callSuccessHandler(FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha")))
                .endsWith("error=EMAIL_UNVERIFIED_LINK");

        verify(mail.sentTo("asha@gmail.com").get(0).token()); // the real owner of the inbox verifies

        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT provider FROM founder_identity ORDER BY provider", String.class))
                .containsExactly("EMAIL", "GOOGLE");
    }

    // ---- 3. Google first, then email sign-up: 409 with a hint -----------------------------------

    @Test
    void googleFirst_thenEmailSignupWithTheSameEmail_is409WithAResetPasswordHint() throws Exception {
        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());

        signup("asha@gmail.com").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"))
                .andExpect(jsonPath("$.detail", containsString("reset password")))
                .andExpect(jsonPath("$.detail", containsString("Google")));

        assertThat(founders.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT password_hash IS NULL FROM founder", Boolean.class)).isTrue();
        assertThat(mail.sentTo("asha@gmail.com")).isEmpty(); // no verification email for a refused sign-up
    }

    @Test
    void anEmailAccountWithAPassword_getsThePlain409_withoutTheHint() throws Exception {
        signup("asha@gmail.com").andExpect(status().isCreated());

        signup("asha@gmail.com").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"))
                .andExpect(jsonPath("$.detail").value("An account with this email already exists"));
    }

    @Test
    void theHintWorks_googleFounderAddsAPasswordThroughResetPassword_andEmailLoginThenWorks() throws Exception {
        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());
        signup("asha@gmail.com").andExpect(status().isConflict());
        login("asha@gmail.com", PASSWORD).andExpect(status().isUnauthorized()); // no password yet

        post("/api/v1/auth/forgot-password", Map.of("email", "asha@gmail.com")).andExpect(status().isOk());
        post("/api/v1/auth/reset-password",
                Map.of("token", mail.sentTo("asha@gmail.com").get(0).token(), "newPassword", PASSWORD))
                .andExpect(status().isOk());

        login("asha@gmail.com", PASSWORD).andExpect(status().isOk());
        assertThat(founders.count()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT provider FROM founder_identity ORDER BY provider", String.class))
                .containsExactly("EMAIL", "GOOGLE");
    }

    // ---- a second login of the same provider ----------------------------------------------------

    @Test
    void aDifferentGoogleAccountWithTheSameEmail_isNotAttached_409ProviderAlreadyLinked() throws Exception {
        // E.g. the address was recycled: google-sub-2 now owns an email that google-sub-1 used to own.
        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());

        String location = callSuccessHandler(FakeOAuthLogins.google("google-sub-2", "asha@gmail.com", true, "Someone else"));

        assertThat(location).isEqualTo(CALLBACK + "?error=PROVIDER_ALREADY_LINKED");
        assertThat(jdbc.queryForList("SELECT provider_subject FROM founder_identity", String.class))
                .containsExactly("google-sub-1");
    }

    @Test
    void aGoogleAccountLinkedToAnotherFounder_staysWithThatFounder() throws Exception {
        exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk());
        founders.save(aFounder().withEmail("ravi@gmail.com").verified().build());

        // Ravi's email, but google-sub-1 belongs to Asha: sub is matched first, so this signs in as Asha.
        exchange(googleSignIn("google-sub-1", "ravi@gmail.com")).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM founder_identity", Integer.class)).isEqualTo(1);
    }

    // ---- GET /api/v1/me/identities ----------------------------------------------------------------

    @Test
    void identities_listsEverySignInMethod_withWhenItWasLinked_oldestFirst() throws Exception {
        signup("asha@gmail.com");
        verify(mail.sentTo("asha@gmail.com").get(0).token());
        JsonNode tokens = body(exchange(googleSignIn("google-sub-1", "asha@gmail.com")).andExpect(status().isOk()));
        onboard(tokens); // /me/identities, like everything except /me, is closed to a founder who has not onboarded

        mockMvc.perform(get("/api/v1/me/identities").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].provider").value("EMAIL"))
                .andExpect(jsonPath("$[1].provider").value("GOOGLE"))
                .andExpect(jsonPath("$[0].linkedAt").isNotEmpty())
                .andExpect(jsonPath("$[1].linkedAt").isNotEmpty())
                // the provider's own id for the person is not shown
                .andExpect(jsonPath("$[1].providerSubject").doesNotExist())
                .andExpect(jsonPath("$[1].subject").doesNotExist());
    }

    @Test
    void identities_showsOnlyTheCallersOwn() throws Exception {
        founders.save(aFounder().withEmail("ravi@example.com").verified()
                .withIdentity(IdentityProvider.GOOGLE, "ravis-sub").withIdentity(IdentityProvider.EMAIL, "ravi@example.com").build());

        mockMvc.perform(get("/api/v1/me/identities").header(HttpHeaders.AUTHORIZATION, auth.newFounderBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void identities_needsAToken() throws Exception {
        mockMvc.perform(get("/api/v1/me/identities")).andExpect(status().isUnauthorized());
    }

    // ---- the database guard -----------------------------------------------------------------------

    @Test
    void database_allowsOnlyOneIdentityPerProviderPerFounder() {
        String founderId = jdbc.queryForObject(
                "INSERT INTO founder (email) VALUES ('asha@gmail.com') RETURNING id::text", String.class);
        jdbc.update("INSERT INTO founder_identity (founder_id, provider, provider_subject) VALUES (?::uuid, 'GOOGLE', 'sub-1')", founderId);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO founder_identity (founder_id, provider, provider_subject) VALUES (?::uuid, 'GOOGLE', 'sub-2')", founderId))
                .hasMessageContaining("founder_identity_founder_provider_unique");
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private String googleSignIn(String sub, String email) throws Exception {
        String location = callSuccessHandler(FakeOAuthLogins.google(sub, email, true, "Asha Rao"));
        String code = UriComponentsBuilder.fromUri(URI.create(location)).build().getQueryParams().getFirst("code");
        assertThat(code).as("redirect: " + location).isNotBlank();
        return code;
    }

    private String callSuccessHandler(OAuth2AuthenticationToken login) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(new MockHttpServletRequest(), response, login);
        return response.getRedirectedUrl();
    }

    private ResultActions exchange(String code) throws Exception {
        return post("/api/v1/auth/oauth/exchange", Map.of("code", code));
    }

    private ResultActions signup(String email) throws Exception {
        return post("/api/v1/auth/signup", Map.of("email", email, "password", PASSWORD));
    }

    private ResultActions verify(String token) throws Exception {
        return post("/api/v1/auth/verify", Map.of("token", token)).andExpect(status().isNoContent());
    }

    private ResultActions login(String email, String password) throws Exception {
        return post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private ResultActions post(String url, Map<String, String> body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private void onboard(JsonNode tokens) throws Exception {
        Map<String, String> profile = Map.of("founderName", "Asha Rao", "startupName", "Acme Labs", "city", "Hyderabad",
                "stageId", jdbc.queryForObject("SELECT id::text FROM stage LIMIT 1", String.class),
                "sectorId", jdbc.queryForObject("SELECT id::text FROM sector LIMIT 1", String.class));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/me/onboarding")
                .header(HttpHeaders.AUTHORIZATION, bearer(tokens)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(profile))).andExpect(status().isOk());
    }

    private String onlyFounderId() {
        List<String> ids = jdbc.queryForList("SELECT id::text FROM founder", String.class);
        assertThat(ids).hasSize(1);
        return ids.get(0);
    }

    private String idFromMe(JsonNode tokens) throws Exception {
        return json.readTree(mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String bearer(JsonNode tokens) {
        return "Bearer " + tokens.get("accessToken").asText();
    }
}
