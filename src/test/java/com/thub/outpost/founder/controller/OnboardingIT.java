package com.thub.outpost.founder.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FakeEmailSender;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.LinkedHashMap;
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
 * OP-023 through the real security chain and a real Postgres. The founder in these tests really signs up, verifies
 * and logs in, so the token, the gate and the onboarding endpoint are exercised together.
 */
class OnboardingIT extends AbstractIntegrationTest {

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
    FakeEmailSender mail;
    @Autowired
    TestAuth auth;

    String stageId;
    String sectorId;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder", "grant");
        mail.clear();
        stageId = jdbc.queryForObject("SELECT id::text FROM stage ORDER BY sort_order LIMIT 1", String.class);
        sectorId = jdbc.queryForObject("SELECT id::text FROM sector ORDER BY sort_order LIMIT 1", String.class);
    }

    // ---- the story's flow ------------------------------------------------------------------------

    @Test
    void aNewFounder_isBlockedFromGrants_untilOnboarding_thenAllowed_andOnboardingTwiceIs409() throws Exception {
        String bearer = newFounderBearer();

        grants(bearer).andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"))
                .andExpect(jsonPath("$.status").value(403));

        onboard(bearer, profile()).andExpect(status().isOk());

        grants(bearer).andExpect(status().isOk()); // the same token: the gate reads the founder fresh each request
        onboard(bearer, profile()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_ONBOARDED"));
    }

    @Test
    void aMissingCity_is400_withAFieldError_andTheFounderIsStillBlocked() throws Exception {
        String bearer = newFounderBearer();
        Map<String, Object> body = profile();
        body.remove("city");

        onboard(bearer, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'city')]").isNotEmpty());

        grants(bearer).andExpect(status().isForbidden());
    }

    // ---- /me before and after --------------------------------------------------------------------

    @Test
    void me_worksBeforeOnboarding_andShowsOnboardedFalse_thenTrueWithTheProfile() throws Exception {
        String bearer = newFounderBearer();

        me(bearer).andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarded").value(false))
                .andExpect(jsonPath("$.founderName").value((Object) null))
                .andExpect(jsonPath("$.stage").value((Object) null));

        onboard(bearer, profile()).andExpect(status().isOk());

        me(bearer).andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarded").value(true))
                .andExpect(jsonPath("$.founderName").value("Asha Rao"))
                .andExpect(jsonPath("$.startupName").value("Acme Labs"))
                .andExpect(jsonPath("$.stage.id").value(stageId))
                .andExpect(jsonPath("$.sector.id").value(sectorId))
                .andExpect(jsonPath("$.city").value("Hyderabad"))
                .andExpect(jsonPath("$.website").value("https://acme.example"));
    }

    @Test
    void onboarding_returnsTheUpdatedFounder() throws Exception {
        onboard(newFounderBearer(), profile()).andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarded").value(true))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // ---- validation ------------------------------------------------------------------------------

    @Test
    void everyRequiredField_isRequired() throws Exception {
        String bearer = newFounderBearer();
        for (String field : new String[] {"founderName", "startupName", "stageId", "sectorId", "city"}) {
            Map<String, Object> body = profile();
            body.remove(field);
            onboard(bearer, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[?(@.field == '" + field + "')]").isNotEmpty());
        }
        Map<String, Object> blank = profile();
        blank.put("founderName", "   ");
        onboard(bearer, blank).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'founderName')]").isNotEmpty());

        assertThat(jdbc.queryForObject("SELECT onboarded FROM founder", Boolean.class)).isFalse();
    }

    @Test
    void severalProblemsAreReportedTogether() throws Exception {
        onboard(newFounderBearer(), Map.of("website", "not a url")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(6)); // five required fields + the website
    }

    @Test
    void anUnknownStageOrSector_is400_namingTheField() throws Exception {
        String bearer = newFounderBearer();
        Map<String, Object> body = profile();
        body.put("stageId", UUID.randomUUID().toString());
        body.put("sectorId", UUID.randomUUID().toString());

        onboard(bearer, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'stageId')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'sectorId')]").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT onboarded FROM founder", Boolean.class)).isFalse();
    }

    @Test
    void aDeactivatedStage_cannotBeChosen() throws Exception {
        String bearer = newFounderBearer();
        jdbc.update("UPDATE stage SET active = false WHERE id = ?::uuid", stageId);
        try {
            onboard(bearer, profile()).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[?(@.field == 'stageId')]").isNotEmpty());
        } finally {
            jdbc.update("UPDATE stage SET active = true WHERE id = ?::uuid", stageId);
        }
    }

    @Test
    void theWebsiteIsOptional_aBlankOneBecomesNull_aBadOneIs400() throws Exception {
        String bearer = newFounderBearer();
        Map<String, Object> body = profile();
        body.put("website", "ftp://not-allowed");
        onboard(bearer, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'website')]").isNotEmpty());

        body.put("website", "");
        onboard(bearer, body).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT website IS NULL FROM founder", Boolean.class)).isTrue();
    }

    @Test
    void noWebsiteAtAll_isFine() throws Exception {
        Map<String, Object> body = profile();
        body.remove("website");

        onboard(newFounderBearer(), body).andExpect(status().isOk()).andExpect(jsonPath("$.website").value((Object) null));
    }

    @Test
    void textIsTrimmed() throws Exception {
        Map<String, Object> body = profile();
        body.put("founderName", "  Asha Rao  ");
        body.put("city", "  Hyderabad ");

        onboard(newFounderBearer(), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.founderName").value("Asha Rao"))
                .andExpect(jsonPath("$.city").value("Hyderabad"));
    }

    // ---- what the gate lets through, and who it never touches -----------------------------------

    @Test
    void anAdmin_isNeverGated() throws Exception {
        grants(auth.newAdminBearer()).andExpect(status().isOk());
    }

    @Test
    void anAnonymousRequest_isStill401_notOnboardingRequired() throws Exception {
        mockMvc.perform(get("/api/v1/grants")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void anOnboardingRequestWithoutAToken_is401() throws Exception {
        mockMvc.perform(post("/api/v1/me/onboarding").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(profile()))).andExpect(status().isUnauthorized());
    }

    @Test
    void authEndpointsAndPublicUrlsKeepWorking_evenWithANotOnboardedToken() throws Exception {
        String bearer = newFounderBearer();

        // /auth/** is open before onboarding (a logged-in client can still log in or refresh)...
        mockMvc.perform(post("/api/v1/auth/login").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", EMAIL, "password", PASSWORD))))
                .andExpect(status().isOk());
        // ...and so are the public URLs.
        mockMvc.perform(get("/actuator/health").header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs").header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
    }

    @Test
    void theIdentitiesEndpoint_isClosedUntilOnboarding_likeEverythingExceptMe() throws Exception {
        String bearer = newFounderBearer();

        mockMvc.perform(get("/api/v1/me/identities").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"));

        onboard(bearer, profile()).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/me/identities").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
    }

    @Test
    void aFounderOnboardedByTestAuth_reachesGrantsDirectly() throws Exception {
        grants(auth.newFounderBearer()).andExpect(status().isOk());
        grants(auth.newNotOnboardedFounderBearer()).andExpect(status().isForbidden());
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /** A real founder: signs up, verifies the email from the captured message, logs in. Returns the Bearer header. */
    private String newFounderBearer() throws Exception {
        postJson("/api/v1/auth/signup", Map.of("email", EMAIL, "password", PASSWORD)).andExpect(status().isCreated());
        postJson("/api/v1/auth/verify", Map.of("token", mail.sentTo(EMAIL).get(0).token())).andExpect(status().isNoContent());
        JsonNode tokens = json.readTree(postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        return "Bearer " + tokens.get("accessToken").asText();
    }

    private Map<String, Object> profile() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("founderName", "Asha Rao");
        body.put("startupName", "Acme Labs");
        body.put("stageId", stageId);
        body.put("sectorId", sectorId);
        body.put("city", "Hyderabad");
        body.put("website", "https://acme.example");
        return body;
    }

    private ResultActions onboard(String bearer, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/v1/me/onboarding").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions grants(String bearer) throws Exception {
        return mockMvc.perform(get("/api/v1/grants").header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private ResultActions me(String bearer) throws Exception {
        return mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private ResultActions postJson(String url, Map<String, String> body) throws Exception {
        return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }
}
